package com.example.persistence

import dev.viaduct.persistence.runtime.db.PgGraphqlClient
import dev.viaduct.persistence.runtime.db.PgGraphqlEntity
import dev.viaduct.persistence.runtime.db.PgGraphqlMutationClient
import io.ktor.client.HttpClient
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.json.*
import java.util.ServiceLoader

/** Implemented by each owning tenant. No SQL table or schema routing is performed at runtime. */
interface StorageModule {
    val models: List<RecordModel>
    val functions: Set<String>
}

class RecordModel(val name: String, val fields: List<String>) {
    @OptIn(ExperimentalSerializationApi::class)
    constructor(name: String, descriptor: SerialDescriptor) : this(
        name, (0 until descriptor.elementsCount).map(descriptor::getElementName),
    )

    val entity = PgGraphqlEntity(name)
    fun selection(fields: List<String> = this.fields): String = fields.joinToString(" ") {
        val field = graphqlName(it)
        if (it == field) field else "$it: $field"
    }
}

/** Shared transport; records and atomic operations are declared by the tenant modules. */
class ModulePersistence(
    http: HttpClient,
    endpoint: String,
    token: String,
    key: String,
    modules: List<StorageModule> = installedModules,
) {
    private val client = PgGraphqlClient(http, endpoint)
    private val mutations = PgGraphqlMutationClient(http, endpoint)
    // Supabase's opaque service keys authenticate through apikey only. User JWTs always
    // travel with the request, allowing PostgREST and pg_graphql to enforce caller RLS.
    private val headers = buildMap {
        put("apikey", key)
        if (!token.startsWith("sb_secret_") && !token.startsWith("sb_publishable_")) {
            put("Authorization", "Bearer $token")
        }
    }
    private val models = modules.flatMap { it.models }.also { records ->
        require(records.map { it.name }.distinct().size == records.size) { "Duplicate module record ownership" }
    }.associateBy { it.name }
    private val functions = modules.flatMap { it.functions }.also {
        require(it.distinct().size == it.size) { "Duplicate module operation ownership" }
    }.toSet()

    suspend fun select(name: String, configure: RecordQuery.() -> Unit = {}): JsonArray {
        val model = models.getValue(name)
        val query = RecordQuery().apply(configure)
        // The context-free library API traverses the full collection. Public API
        // connections continue to use DbClient.fetchConnection and Viaduct paging.
        val rows = client.select(
            entity = model.entity,
            selection = model.selection(query.fields ?: model.fields),
            filter = query.filter,
            orderBy = query.orderBy,
            headers = headers,
        )
        return JsonArray(rows.take(query.limit))
    }

    suspend fun insert(name: String, configure: RecordQuery.() -> Unit): JsonArray = mutate(name, "insert", configure)
    suspend fun update(name: String, configure: RecordQuery.() -> Unit): JsonArray = mutate(name, "update", configure)
    suspend fun delete(name: String, configure: RecordQuery.() -> Unit): JsonArray = mutate(name, "delete", configure)

    private suspend fun mutate(name: String, operation: String, configure: RecordQuery.() -> Unit): JsonArray {
        val model = models.getValue(name)
        val query = RecordQuery().apply(configure)
        require(operation == "insert" || query.filter.isNotEmpty()) { "A mutation filter is required" }
        val selection = "records { ${model.selection()} }"
        val payload = when (operation) {
            "insert" -> mutations.insert(model.entity, JsonArray(listOf(query.values)), selection, headers)
            "update" -> mutations.update(model.entity, query.values, query.filter, Int.MAX_VALUE, selection, headers)
            else -> mutations.delete(model.entity, query.filter, Int.MAX_VALUE, selection, headers)
        }
        return payload.getValue("records").jsonArray
    }

    /** Invoke a module-owned atomic domain operation, preserving its database transaction. */
    suspend fun function(name: String, input: JsonObject = buildJsonObject {}): JsonElement {
        require(name in functions) { "No module owns persistence operation '$name'" }
        val value = client.execute(
            "mutation Operation(\$input: JSON!) { $name(input: \$input) }",
            buildJsonObject { put("input", input.toString()) }, name, headers,
        )
        return Json.parseToJsonElement(value.jsonPrimitive.content).jsonObject.getValue("result")
    }

    companion object {
        private val installedModules by lazy { ServiceLoader.load(StorageModule::class.java).toList() }
    }
}

/** Structured pg_graphql arguments. Values are always encoded as variables, never query text. */
class RecordQuery {
    private val predicates = mutableListOf<JsonObject>()
    internal val filter: JsonObject get() = when (predicates.size) {
        0 -> buildJsonObject {}
        1 -> predicates.single()
        else -> buildJsonObject { put("and", JsonArray(predicates)) }
    }
    internal var fields: List<String>? = null
    internal var orderBy = JsonArray(emptyList())
    internal var values = buildJsonObject {}
    var limit: Int = Int.MAX_VALUE
        set(value) { require(value > 0); field = value }

    fun fields(vararg names: String) { fields = names.toList() }
    fun order(field: String, ascending: Boolean = true) {
        orderBy = JsonArray(listOf(buildJsonObject { put(graphqlName(field), if (ascending) "AscNullsLast" else "DescNullsLast") }))
    }
    fun values(encoded: String) {
        values = JsonObject(Json.parseToJsonElement(encoded).jsonObject.mapKeys { graphqlName(it.key) }.mapValues { (field, value) ->
            if (field.endsWith("At") && value is JsonPrimitive && value.isString && value.content == "now()") JsonPrimitive(java.time.Instant.now().toString()) else value
        })
    }
    private fun predicate(field: String, operator: String, value: JsonElement): JsonObject = buildJsonObject {
        put(graphqlName(field), buildJsonObject { put(operator, value) })
    }
    fun eq(field: String, value: String) { predicates += predicate(field, "eq", JsonPrimitive(value)) }
    fun eq(field: String, value: Boolean) { predicates += predicate(field, "eq", JsonPrimitive(value)) }
    fun neq(field: String, value: String) { predicates += predicate(field, "neq", JsonPrimitive(value)) }
    fun ilike(field: String, value: String) { predicates += predicate(field, "ilike", JsonPrimitive(value)) }
    fun oneOf(field: String, values: List<String>) { predicates += predicate(field, "in", JsonArray(values.map(::JsonPrimitive))) }
}

internal fun graphqlName(name: String): String = name.trimStart('_').split('_').let { parts ->
    parts.first() + parts.drop(1).joinToString("") { it.replaceFirstChar(Char::uppercase) }
}.also { require(Regex("[_A-Za-z][_0-9A-Za-z]*").matches(it)) { "Invalid persistence field '$name'" } }
