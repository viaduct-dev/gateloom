@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.subtree

import com.example.resolvers.graphQLContext
import dev.viaduct.persistence.pggraphql.translation.PgGraphqlTranslation
import dev.viaduct.persistence.pggraphql.translation.PgGraphqlTranslationSchema
import graphql.language.AstPrinter
import graphql.language.Document
import graphql.language.FragmentDefinition
import graphql.language.FragmentSpread
import graphql.language.SelectionSet as GraphqlSelectionSet
import graphql.parser.Parser
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import viaduct.api.context.ExecutionContext
import viaduct.api.context.ResolverExecutionContext
import viaduct.api.mapping.GRTDomain
import viaduct.api.mapping.JsonDomain
import viaduct.api.reflect.CompositeField
import viaduct.api.reflect.Type
import viaduct.api.select.OutputSelectionFragment
import viaduct.api.select.SelectionSet
import viaduct.api.types.CompositeOutput
import viaduct.api.types.NodeObject
import viaduct.api.types.Query
import viaduct.apiannotations.InternalApi

class SubtreeClient(
    private val httpClient: HttpClient,
    private val endpoint: String,
    /** Supabase anon key — PostgREST/Kong require this on every request, same as SupabaseClient. */
    private val apiKey: String? = null,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val translationSchema = PgGraphqlTranslationSchema.decode(
        checkNotNull(
            SubtreeClient::class.java.classLoader.getResource(
                PgGraphqlTranslationSchema.RESOURCE
            )
        ) {
            "Generated pg_graphql translation schema is missing"
        }.readText()
    )

    private suspend fun <T : CompositeOutput> fetch(
        ctx: ExecutionContext,
        subtree: Subtree,
        fragment: OutputSelectionFragment<T>,
    ): T {
        if (fragment.isEmpty()) {
            return buildJsonObject {
                put("__typename", fragment.type.name)
            }.toGRT(ctx, fragment)
        }
        val fragmentDoc = PgGraphqlTranslation.translateSelectionDocument(
            fragment.document,
            translationSchema,
        )
        val response = fetchJson(ctx, subtree.root, fragmentDoc)
        return PgGraphqlTranslation.restoreViaductResponseShape(response)
            .jsonObject
            .toGRT(ctx, fragment)
    }

    suspend fun <T> fetchNode(
        ctx: ResolverExecutionContext<out Query>,
        subtree: Subtree,
        ownedFragment: OutputSelectionFragment<T>,
        requestedSelections: SelectionSet<T>,
    ): T where T : CompositeOutput, T : NodeObject {
        val referenceSelections = requestedNodeReferenceSelections(
            requestedSelections,
            ownedFragment,
        )
        if (referenceSelections.isEmpty()) {
            return fetch(ctx, subtree, ownedFragment)
        }

        val document = addNodeReferenceFragment(
            ownedFragment.document,
            ownedFragment.type.name,
            referenceSelections.map(NodeReferenceSelection::upstreamSelection),
        )
        val fragmentDoc = PgGraphqlTranslation.translateSelectionDocument(
            document,
            translationSchema,
        )
        val response = fetchJson(ctx, subtree.root, fragmentDoc)
        val restored = PgGraphqlTranslation.restoreViaductResponseShape(response).jsonObject
        val baseJson = if (ownedFragment.isEmpty()) {
            buildJsonObject { put("__typename", ownedFragment.type.name) }
        } else {
            buildJsonObject {
                restored.forEach { (key, value) ->
                    if (referenceSelections.none { it.responseKeys.contains(key) }) {
                        put(key, value)
                    }
                }
            }
        }
        val base = baseJson.toGRT(ctx, ownedFragment)
        return attachNodeReferences(
            base,
            restored,
            referenceSelections,
            ctx,
        )
    }

    suspend fun fetchUuidIds(
        ctx: ExecutionContext,
        collectionField: String,
        arguments: String = "",
        variableDefinitions: String = "",
        variables: JsonObject = buildJsonObject {},
    ): List<String> {
        val operation = if (variableDefinitions.isBlank()) {
            "query"
        } else {
            "query($variableDefinitions)"
        }
        val root = SubtreeRoot(
            field = collectionField,
            arguments = arguments,
            variableDefinitions = variableDefinitions,
            variables = variables,
        )
        val data = postSubtreeQuery(
            ctx,
            root,
            """
            $operation {
              $collectionField$arguments {
                edges {
                  node {
                    uuidId
                  }
                }
              }
            }
            """.trimIndent(),
        )
        val edges = data["edges"]?.jsonArray
            ?: error("Subtree response for '$collectionField' did not include 'edges'")
        return edges.map { edge ->
            edge.jsonObject["node"]?.jsonObject?.get("uuidId")?.jsonPrimitive?.content
                ?: error("Subtree response for '$collectionField' had an edge with no 'uuidId'")
        }
    }

    private suspend fun postSubtreeQuery(
        ctx: ExecutionContext,
        root: SubtreeRoot,
        queryText: String,
    ): JsonObject {
        val response = httpClient.post(endpoint) {
            header("Authorization", "Bearer ${ctx.graphQLContext.accessToken}")
            apiKey?.let { header("apikey", it) }
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(GraphQLRequest.serializer(), GraphQLRequest(
                query = queryText,
                variables = root.variables,
            )))
        }
        val envelope = json.parseToJsonElement(response.bodyAsText()).jsonObject
        envelope["errors"]?.let { error("Subtree fetch failed: $it") }
        return envelope["data"]?.jsonObject?.get(root.responseKey)?.jsonObject
            ?: error("Subtree response did not include '${root.responseKey}'")
    }

    private suspend fun fetchJson(
        ctx: ExecutionContext,
        root: SubtreeRoot,
        fragmentDoc: String,
    ): JsonObject {
        val queryText = PgGraphqlTranslation.buildRootQuery(
            field = root.field,
            arguments = root.arguments,
            variableDefinitions = root.variableDefinitions,
            fragmentDocument = fragmentDoc,
            singleViaFilteredCollection = root.singleViaFilteredCollection,
        )
        val data = postSubtreeQuery(ctx, root, queryText)
        if (!root.singleViaFilteredCollection) return data
        val edges = data["edges"]?.jsonArray
            ?: error("Subtree response for '${root.responseKey}' did not include 'edges'")
        return edges.firstOrNull()?.jsonObject?.get("node")?.jsonObject
            ?: error("Subtree response for '${root.responseKey}' matched no rows")
    }

    /**
     * Finds requested Node-valued fields from generated GRT reflection. Collection element
     * types come from the generated pg_graphql translation schema, so this stays generic as
     * persistent GraphQL types and relationships are added.
     */
    @Suppress("UNCHECKED_CAST")
    private fun <T> requestedNodeReferenceSelections(
        requestedSelections: SelectionSet<T>,
        ownedFragment: OutputSelectionFragment<T>,
    ): List<NodeReferenceSelection> where T : CompositeOutput, T : NodeObject {
        val fieldsClass = Class.forName("${ownedFragment.type.kcls.java.name}\$Fields")
        val fieldsInstance = fieldsClass.getField("INSTANCE").get(null)
        return fieldsClass.methods
            .asSequence()
            .filter {
                it.parameterCount == 0 &&
                    CompositeField::class.java.isAssignableFrom(it.returnType)
            }
            .mapNotNull { it.invoke(fieldsInstance) as? CompositeField<T, *> }
            .filter { requestedSelections.contains(it) }
            .mapNotNull { field ->
                when {
                    translationSchema.collectionElementType(field.type.name) != null ->
                        NodeReferenceSelection(
                            fieldName = field.name,
                            targetType = field.type,
                            isCollection = true,
                            nodeType = collectionElementType(field.type),
                        )
                    NodeObject::class.java.isAssignableFrom(field.type.kcls.java) ->
                        NodeReferenceSelection(
                            fieldName = field.name,
                            targetType = field.type,
                            isCollection = false,
                            nodeType = field.type,
                        )
                    else -> null
                }
            }
            .distinctBy(NodeReferenceSelection::fieldName)
            .toList()
    }

    @Suppress("UNCHECKED_CAST")
    private fun collectionElementType(collectionType: Type<*>): Type<*> {
        val elementTypeName = checkNotNull(
            translationSchema.collectionElementType(collectionType.name)
        )
        val reflectionClass = Class.forName(
            "${collectionType.kcls.java.packageName}.$elementTypeName\$Reflection"
        )
        return reflectionClass.getField("INSTANCE").get(null) as Type<*>
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> attachNodeReferences(
        base: T,
        response: JsonObject,
        references: List<NodeReferenceSelection>,
        ctx: ResolverExecutionContext<out Query>,
    ): T where T : CompositeOutput, T : NodeObject {
        val builder = base::class.java.getMethod("toBuilder").invoke(base)
        references.forEach { reference ->
            val fieldValue = if (reference.isCollection) {
                val nodes = response[reference.fieldName]
                    ?.jsonObject
                    ?.get("nodes")
                    ?.jsonArray
                    .orEmpty()
                    .map { node ->
                        nodeRef(
                            ctx,
                            reference.nodeType,
                            node.jsonObject["uuidId"]!!.jsonPrimitive.content,
                        )
                    }
                val collectionBuilderClass =
                    Class.forName("${reference.targetType.kcls.java.name}\$Builder")
                val collectionBuilder = collectionBuilderClass
                    .getConstructor(ExecutionContext::class.java)
                    .newInstance(ctx)
                collectionBuilderClass.getMethod("nodes", List::class.java)
                    .invoke(collectionBuilder, nodes)
                collectionBuilderClass.getMethod("build").invoke(collectionBuilder)
            } else {
                val value = response[reference.responseAlias]
                if (value == null || value is JsonNull) {
                    null
                } else {
                    nodeRef(ctx, reference.nodeType, value.jsonPrimitive.content)
                }
            }
            val setter = builder::class.java.methods.single {
                it.name == reference.fieldName && it.parameterCount == 1
            }
            setter.invoke(builder, fieldValue)
        }
        return builder::class.java.getMethod("build").invoke(builder) as T
    }

    @Suppress("UNCHECKED_CAST")
    private fun nodeRef(
        ctx: ResolverExecutionContext<out Query>,
        type: Type<*>,
        internalId: String,
    ): NodeObject = ctx.nodeRef(ctx.globalIDFor(type as Type<NodeObject>, internalId))

    private fun addNodeReferenceFragment(
        document: String,
        typeName: String,
        selections: List<String>,
    ): String {
        val parsed = Parser().parseDocument(document)
        val spread = FragmentSpread.newFragmentSpread("ViaductNodeReferences").build()
        val definitions = parsed.definitions.map { definition ->
            if (definition is FragmentDefinition && definition.name == "Main") {
                definition.transform { builder ->
                    builder.selectionSet(
                        GraphqlSelectionSet.newSelectionSet(
                            definition.selectionSet.selections + spread
                        ).build()
                    )
                }
            } else {
                definition
            }
        }.toMutableList()
        val referenceFragment = Parser().parseDocument(
            """
            fragment ViaductNodeReferences on $typeName {
              ${selections.joinToString("\n")}
            }
            """.trimIndent()
        ).getFirstDefinitionOfType(FragmentDefinition::class.java).orElseThrow()
        definitions += referenceFragment
        return AstPrinter.printAstCompact(
            Document.newDocument().definitions(definitions).build()
        )
    }

    private data class NodeReferenceSelection(
        val fieldName: String,
        val targetType: Type<*>,
        val isCollection: Boolean,
        val nodeType: Type<*>,
    ) {
        val responseAlias: String = "_viaduct_ref_$fieldName"
        val responseKeys: Set<String> =
            if (isCollection) setOf(fieldName) else setOf(responseAlias)
        // Generated direct foreign-key fields use the default `<relationship>Id` convention.
        // Custom persistence naming will need to expose this mapping in translation metadata.
        val upstreamSelection: String =
            if (isCollection) {
                "$fieldName { nodes { uuidId } }"
            } else {
                "$responseAlias: ${fieldName}Id"
            }
    }
}

data class SubtreeRoot(
    val field: String,
    val arguments: String = "",
    val variableDefinitions: String = "",
    val variables: JsonObject = buildJsonObject {},
    val responseKey: String = field,
    /**
     * True for single-entity lookups implemented as `field(filter: {...}) { edges { node {
     * ...Main } } }` — pg_graphql has no dedicated "by id" field, so every filtered lookup goes
     * through the same Connection shape as a list query. False for genuine list fetches, where
     * the forwarded fragment is already Collection/Connection-shaped and spreads directly onto
     * the root field.
     */
    val singleViaFilteredCollection: Boolean = false,
)

data class Subtree(val root: SubtreeRoot)

@Suppress("UNCHECKED_CAST")
@OptIn(InternalApi::class)
private fun <T : CompositeOutput> JsonObject.toGRT(ctx: ExecutionContext, selections: SelectionSet<T>): T {
    val jsonString = Json.encodeToString(JsonElement.serializer(), this)
    return JsonDomain.forSelectionSet(ctx, selections).mapperTo(GRTDomain.forSelectionSet(ctx, selections))(jsonString) as T
}

@Serializable
private data class GraphQLRequest(val query: String, val variables: JsonElement)
