@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.subtree

import com.example.resolvers.graphQLContext
import dev.viaduct.persistence.pggraphql.translation.PgGraphqlTranslation
import dev.viaduct.persistence.pggraphql.translation.PgGraphqlTranslationSchema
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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import viaduct.api.context.ExecutionContext
import viaduct.api.mapping.GRTDomain
import viaduct.api.mapping.JsonDomain
import viaduct.api.select.OutputSelectionFragment
import viaduct.api.select.SelectionSet
import viaduct.api.types.CompositeOutput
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

    suspend fun <T : CompositeOutput> fetch(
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

    /**
     * Like [fetch], but for GraphQL fields whose Viaduct return type is a bare `[T!]!` list
     * rather than a `Collection` wrapper type (e.g. `persons: [Person!]!`, unlike
     * `groups: GroupCollection!`). Since there's no wrapper type, [fragment] is typed by
     * the element type `T` directly — its Main fragment's type condition is already `T`'s
     * pg_graphql type name, so (unlike [fetch]) no Collection->Connection rewrite is needed.
     * Every element's flat node JSON is mapped individually through the same
     * `OutputSelectionFragment<T>`.
     */
    suspend fun <T : CompositeOutput> fetchList(
        ctx: ExecutionContext,
        subtree: Subtree,
        fragment: OutputSelectionFragment<T>,
    ): List<T> {
        val fragmentDoc = PgGraphqlTranslation.translateSelectionDocument(
            document = fragment.document,
            schema = translationSchema,
            rewriteCollectionTypes = false,
        )
        val nodes = fetchJsonEdges(ctx, subtree.root, fragmentDoc)
        return nodes.map { it.toGRT(ctx, fragment) }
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

    /** Fetches every `edges[].node` from a Connection, for [fetchList]'s bare-list case. */
    private suspend fun fetchJsonEdges(
        ctx: ExecutionContext,
        root: SubtreeRoot,
        fragmentDoc: String,
    ): List<JsonObject> {
        val queryText = PgGraphqlTranslation.buildRootQuery(
            field = root.field,
            arguments = root.arguments,
            variableDefinitions = root.variableDefinitions,
            fragmentDocument = fragmentDoc,
            singleViaFilteredCollection = true,
        )
        val data = postSubtreeQuery(ctx, root, queryText)
        val edges = data["edges"]?.jsonArray
            ?: error("Subtree response for '${root.responseKey}' did not include 'edges'")
        return edges.map { edge ->
            edge.jsonObject["node"]?.jsonObject
                ?: error("Subtree response for '${root.responseKey}' had an edge with no 'node'")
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
