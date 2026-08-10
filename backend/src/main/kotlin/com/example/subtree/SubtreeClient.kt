@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.subtree

import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import com.example.resolvers.graphQLContext
import graphql.language.AstPrinter
import graphql.language.AstTransformer
import graphql.language.Field
import graphql.language.FragmentDefinition
import graphql.language.InlineFragment
import graphql.language.NodeVisitorStub
import graphql.language.SelectionSet as AstSelectionSet
import graphql.language.TypeName
import graphql.parser.Parser as GraphQLParser
import graphql.util.TraversalControl
import graphql.util.TraverserContext
import graphql.util.TreeTransformerUtil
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
        val fragmentDoc = AstPrinter.printAstCompact(GraphQLParser.parse(fragment.document))
            .collectionTypesToConnectionTypes()
            .nodesToEdges()
        val response = fetchJson(ctx, subtree.root, fragmentDoc)
        return response.edgesToNodes().jsonObject.toGRT(ctx, fragment)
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
        val fragmentDoc = AstPrinter.printAstCompact(GraphQLParser.parse(fragment.document))
            .nodesToEdges()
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
        val variableDefinitions = root.variableDefinitions.takeIf { it.isNotBlank() }?.let { "($it)" }.orEmpty()
        // pg_graphql has no bespoke "by id" field — a single-row lookup is just a filtered
        // Connection, so the spread has to land one level deeper (inside edges.node) than for a
        // genuine list fetch, where the GRT Collection fragment already expects that shape itself.
        val rootSelection = if (root.singleViaFilteredCollection) {
            "${root.field}${root.arguments} { edges { node { ...Main } } } }"
        } else {
            "${root.field}${root.arguments} { ...Main } }"
        }
        val queryText = "query ViaductSubtree$variableDefinitions { $rootSelection $fragmentDoc"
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
        val variableDefinitions = root.variableDefinitions.takeIf { it.isNotBlank() }?.let { "($it)" }.orEmpty()
        val queryText = "query ViaductSubtree$variableDefinitions { ${root.field}${root.arguments} { edges { node { ...Main } } } } $fragmentDoc"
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

/**
 * pg_graphql only exposes Relay-style connections (`{ edges { node { ... } } }`) — there's no
 * mode that produces a flat `nodes` array. Since our own Viaduct schema uses flat `nodes` for
 * GroupCollection/GroupMemberCollection/ExternalGroupAccessCollection (and changing that would
 * ripple into every frontend query and resolver touching those types), SubtreeClient instead
 * adapts at the boundary: every `nodes { ... }` selection sent to pg_graphql is rewritten to
 * `edges { node { ... } }`, and the JSON response is rewritten back (`edges[].node` -> flat
 * array) before it reaches the existing JsonDomain -> GRTDomain mapper.
 */
private val nodesToEdgesVisitor = object : NodeVisitorStub() {
    override fun visitField(node: Field, context: TraverserContext<graphql.language.Node<*>>): TraversalControl {
        val innerSelectionSet = node.selectionSet
        if (node.name != "nodes" || innerSelectionSet == null) return super.visitField(node, context)
        val nodeField = Field.newField("node", innerSelectionSet).build()
        val edgesField = Field.newField(
            "edges",
            AstSelectionSet.newSelectionSet().selection(nodeField).build(),
        ).build()
        return TreeTransformerUtil.changeNode(context, edgesField)
    }
}

private fun String.nodesToEdges(): String =
    AstPrinter.printAstCompact(AstTransformer().transform(graphql.parser.Parser().parseDocument(this), nodesToEdgesVisitor))

/**
 * The Viaduct fragment's type condition names a GRT Collection type (e.g. `GroupCollection`)
 * that doesn't exist in pg_graphql's schema — the equivalent there is the base entity's
 * Connection type (`GroupConnection`, since `groups` was renamed to `Group` for exactly this
 * purpose — see V20260707000000__enable_pg_graphql.sql). Rewriting `<X>Collection` -> `<X>Connection`
 * wherever it appears as a fragment/inline-fragment type condition covers every Collection type
 * generically, with no per-type mapping needed.
 */
private val collectionToConnectionVisitor = object : NodeVisitorStub() {
    override fun visitFragmentDefinition(node: FragmentDefinition, context: TraverserContext<graphql.language.Node<*>>): TraversalControl {
        val typeCondition = node.typeCondition ?: return super.visitFragmentDefinition(node, context)
        val name = typeCondition.name ?: return super.visitFragmentDefinition(node, context)
        if (!name.endsWith("Collection")) return super.visitFragmentDefinition(node, context)
        return TreeTransformerUtil.changeNode(context, node.transform { it.typeCondition(TypeName(connectionTypeName(name))) })
    }

    override fun visitInlineFragment(node: InlineFragment, context: TraverserContext<graphql.language.Node<*>>): TraversalControl {
        val typeCondition = node.typeCondition ?: return super.visitInlineFragment(node, context)
        val name = typeCondition.name ?: return super.visitInlineFragment(node, context)
        if (!name.endsWith("Collection")) return super.visitInlineFragment(node, context)
        return TreeTransformerUtil.changeNode(context, node.transform { it.typeCondition(TypeName(connectionTypeName(name))) })
    }
}

private fun connectionTypeName(collectionTypeName: String): String =
    "${collectionTypeName.removeSuffix("Collection")}Connection"

private fun String.collectionTypesToConnectionTypes(): String =
    AstPrinter.printAstCompact(AstTransformer().transform(graphql.parser.Parser().parseDocument(this), collectionToConnectionVisitor))

/** Reverses [nodesToEdges]: flattens every `edges: [{ node: {...} }]` back into a `nodes: [...]`. */
private fun JsonElement.edgesToNodes(): JsonElement = when (this) {
    is JsonObject -> buildJsonObject {
        for ((key, value) in this@edgesToNodes) {
            if (key == "edges" && value is JsonArray) {
                put("nodes", buildJsonArray {
                    for (edge in value.jsonArray) {
                        add((edge.jsonObject["node"] ?: edge).edgesToNodes())
                    }
                })
            } else {
                put(key, value.edgesToNodes())
            }
        }
    }
    is JsonArray -> buildJsonArray { for (item in this@edgesToNodes) add(item.edgesToNodes()) }
    else -> this
}

@Serializable
private data class GraphQLRequest(val query: String, val variables: JsonElement)
