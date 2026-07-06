@file:OptIn(viaduct.apiannotations.InternalApi::class, viaduct.apiannotations.ExperimentalApi::class)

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
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import com.example.resolvers.graphQLContext
import graphql.language.AstPrinter
import graphql.language.AstTransformer
import graphql.language.Document
import graphql.language.Field
import graphql.language.NodeVisitorStub
import graphql.util.TraversalControl
import graphql.util.TraverserContext
import graphql.util.TreeTransformerUtil
import viaduct.api.context.ExecutionContext
import viaduct.api.internal.InternalSelectionSet
import viaduct.api.mapping.GRTDomain
import viaduct.api.mapping.JsonDomain
import viaduct.api.select.SelectionSet
import viaduct.api.types.CompositeOutput

class SubtreeClient(
    private val httpClient: HttpClient,
    private val configuredEndpoint: String? = null,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val endpoint: String get() = configuredEndpoint?.takeIf { it.isNotBlank() }
        ?: System.getenv("SUBTREE_URL")?.takeIf { it.isNotBlank() }
        ?: error("SUBTREE_URL is required for subtree-owned types")

    suspend fun <T : CompositeOutput> fetch(
        ctx: ExecutionContext,
        subtree: Subtree,
        selections: SelectionSet<T>,
    ): T {
        val fragment = (selections as InternalSelectionSet).engineSelectionSet.toFragment()
        val fragmentDoc = fragment.parsedDocument.stripTypename()
        val response = fetchJson(ctx, subtree.root, fragmentDoc)
        return response.toGRT(ctx, selections)
    }

    private suspend fun fetchJson(
        ctx: ExecutionContext,
        root: SubtreeRoot,
        fragmentDoc: String,
    ): JsonObject {
        val variableDefinitions = root.variableDefinitions.takeIf { it.isNotBlank() }?.let { "($it)" }.orEmpty()
        val response = httpClient.post(endpoint) {
            header("Authorization", "Bearer ${ctx.graphQLContext.accessToken}")
            header("X-User-Id", ctx.graphQLContext.userId)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(GraphQLRequest.serializer(), GraphQLRequest(
                query = "query ViaductSubtree$variableDefinitions { ${root.field}${root.arguments} { ...Main } } $fragmentDoc",
                variables = root.variables,
            )))
        }
        val envelope = json.parseToJsonElement(response.bodyAsText()).jsonObject
        envelope["errors"]?.let { error("Subtree fetch failed: $it") }
        return envelope["data"]?.jsonObject?.get(root.responseKey)?.jsonObject
            ?: error("Subtree response did not include '${root.responseKey}'")
    }
}

data class SubtreeRoot(
    val field: String,
    val arguments: String = "",
    val variableDefinitions: String = "",
    val variables: JsonObject = buildJsonObject {},
    val responseKey: String = field,
)

data class Subtree(val root: SubtreeRoot)

@Suppress("UNCHECKED_CAST")
private fun <T : CompositeOutput> JsonObject.toGRT(ctx: ExecutionContext, selections: SelectionSet<T>): T {
    val jsonString = Json.encodeToString(JsonElement.serializer(), this)
    return JsonDomain.forSelectionSet(ctx, selections).mapperTo(GRTDomain.forSelectionSet(ctx, selections))(jsonString) as T
}

private val stripTypenameVisitor = object : NodeVisitorStub() {
    override fun visitField(node: Field, context: TraverserContext<graphql.language.Node<*>>): TraversalControl =
        if (node.name == "__typename") TreeTransformerUtil.deleteNode(context) else super.visitField(node, context)
}

private fun Document.stripTypename(): String =
    AstPrinter.printAstCompact(AstTransformer().transform(this, stripTypenameVisitor))

@Serializable
private data class GraphQLRequest(val query: String, val variables: JsonElement)
