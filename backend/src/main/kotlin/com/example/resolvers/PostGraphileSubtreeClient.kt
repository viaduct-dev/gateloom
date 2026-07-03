@file:OptIn(viaduct.apiannotations.InternalApi::class)

package com.example.resolvers

import graphql.language.AstPrinter
import graphql.language.Field
import graphql.language.FragmentSpread
import graphql.language.InlineFragment
import graphql.language.Selection
import graphql.language.SelectionSet as GraphQLSelectionSet
import graphql.schema.GraphQLList
import graphql.schema.GraphQLNonNull
import graphql.schema.GraphQLObjectType
import graphql.schema.GraphQLSchema
import graphql.schema.GraphQLType
import graphql.schema.GraphQLTypeUtil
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
import viaduct.api.context.ExecutionContext
import viaduct.api.internal.EngineValueConv
import viaduct.api.internal.InternalContext
import viaduct.api.internal.InternalSelectionSet
import viaduct.api.internal.JsonConv
import viaduct.api.select.SelectionSet
import viaduct.api.types.CompositeOutput
import viaduct.apiannotations.InternalApi
import viaduct.engine.api.EngineObjectData
import viaduct.engine.api.EngineSelectionSet
import viaduct.engine.api.ResolvedEngineObjectData
import viaduct.mapping.graphql.IR

class PostGraphileSubtreeClient(
    private val httpClient: HttpClient,
    private val configuredEndpoint: String? = null,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val endpoint: String get() = configuredEndpoint?.takeIf { it.isNotBlank() }
        ?: System.getenv("POSTGRAPHILE_URL")?.takeIf { it.isNotBlank() }
        ?: error("POSTGRAPHILE_URL is required for DB-owned PostGraphile subtrees")

    @OptIn(InternalApi::class)
    suspend fun <T : CompositeOutput> fetch(
        ctx: ExecutionContext,
        subtree: PostGraphileSubtree,
        selections: SelectionSet<T>,
    ): EngineObjectData.Sync {
        val internalCtx = ctx as InternalContext
        val engineSelectionSet = (selections as? InternalSelectionSet)?.engineSelectionSet
            ?: error("PostGraphile subtree delegation requires Viaduct engine selections")
        val rootType = internalCtx.schema.schema.getObjectType(subtree.rootTypeName)
            ?: error("Unknown Viaduct subtree root type ${subtree.rootTypeName}")
        val selection = engineSelectionSet.renderPostGraphileSelection(internalCtx.schema.schema, rootType, subtree)
        val response = fetchJson(ctx, subtree.root, selection)
        return response.toEngineObjectData(internalCtx, rootType, engineSelectionSet)
    }

    private suspend fun fetchJson(
        ctx: ExecutionContext,
        root: PostGraphileRoot,
        selection: String,
    ): JsonObject {
        val variableDefinitions = root.variableDefinitions.takeIf { it.isNotBlank() }?.let { "($it)" }.orEmpty()
        val response = httpClient.post(endpoint) {
            header("Authorization", "Bearer ${ctx.graphQLContext.accessToken}")
            header("X-User-Id", ctx.graphQLContext.userId)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(GraphQLRequest.serializer(), GraphQLRequest(
                query = "query ViaductPostGraphileSubtree$variableDefinitions { ${root.field}${root.arguments} { $selection } }",
                variables = root.variables,
            )))
        }
        val envelope = json.parseToJsonElement(response.bodyAsText()).jsonObject
        envelope["errors"]?.let { error("PostGraphile subtree fetch failed: $it") }
        return envelope["data"]?.jsonObject?.get(root.responseKey)?.jsonObject
            ?: error("PostGraphile response did not include '${root.responseKey}'")
    }
}

data class PostGraphileRoot(
    val field: String,
    val arguments: String = "",
    val variableDefinitions: String = "",
    val variables: JsonObject = buildJsonObject {},
    val responseKey: String = field,
)

data class PostGraphileSubtree(
    val root: PostGraphileRoot,
    val rootTypeName: String,
)

private fun EngineSelectionSet.renderPostGraphileSelection(
    schema: GraphQLSchema,
    type: GraphQLObjectType,
    subtree: PostGraphileSubtree,
): String {
    val selectionSet = toSelectionSet().toPostGraphileSelectionSet(schema, type)
    return AstPrinter.printAstCompact(selectionSet).removeSurrounding("{", "}")
}

private fun JsonObject.toEngineObjectData(
    ctx: InternalContext,
    type: GraphQLObjectType,
    selectionSet: EngineSelectionSet,
): ResolvedEngineObjectData {
    val jsonString = Json.encodeToString(JsonElement.serializer(), this)
    val conv = JsonConv(ctx.schema, type, selectionSet, JsonConv.AddJsonTypenameField.Never)
    val irValue = conv(jsonString) as IR.Value.Object
    val encoded = irValue.encodeNodeIDs(ctx.schema.schema, type, ctx.globalIDCodec::serialize)
    @Suppress("UNCHECKED_CAST")
    return EngineValueConv(ctx.schema, type, selectionSet).invert(encoded) as ResolvedEngineObjectData
}

private fun IR.Value.Object.encodeNodeIDs(
    schema: GraphQLSchema,
    type: GraphQLObjectType,
    encode: (typeName: String, localId: String) -> String,
): IR.Value.Object {
    val newFields = fields.mapValues { (fieldName, value) ->
        if (fieldName == "id" && type.implementsNode() && value is IR.Value.String) {
            IR.Value.String(encode(type.name, value.value))
        } else {
            val fieldType = type.getFieldDefinition(fieldName)?.type
            if (fieldType != null) value.encodeNodeIDsForType(schema, fieldType, encode) else value
        }
    }
    return IR.Value.Object(name, newFields)
}

private fun IR.Value.encodeNodeIDsForType(
    schema: GraphQLSchema,
    graphQLType: GraphQLType,
    encode: (typeName: String, localId: String) -> String,
): IR.Value = when {
    this is IR.Value.Null -> this
    graphQLType is GraphQLNonNull -> encodeNodeIDsForType(schema, graphQLType.wrappedType, encode)
    graphQLType is GraphQLList ->
        IR.Value.List((this as IR.Value.List).value.map { it.encodeNodeIDsForType(schema, graphQLType.wrappedType, encode) })
    GraphQLTypeUtil.unwrapAll(graphQLType) is GraphQLObjectType -> {
        val objectType = GraphQLTypeUtil.unwrapAll(graphQLType) as GraphQLObjectType
        (this as? IR.Value.Object)?.encodeNodeIDs(schema, objectType, encode) ?: this
    }
    else -> this
}

private fun GraphQLSelectionSet.toPostGraphileSelectionSet(
    schema: GraphQLSchema,
    type: GraphQLObjectType,
): GraphQLSelectionSet {
    val transformedSelections = selections.mapNotNull { selection ->
        selection.toPostGraphileSelection(schema, type)
    }.toMutableList()

    if (type.implementsNode() && transformedSelections.none { it is Field && it.alias == null && it.name == "id" }) {
        transformedSelections.add(0, Field.newField("id").build())
    }

    return transform { builder -> builder.selections(transformedSelections) }
}

private fun Selection<*>.toPostGraphileSelection(
    schema: GraphQLSchema,
    type: GraphQLObjectType,
): Selection<*>? = when (this) {
    is Field -> toPostGraphileField(schema, type)
    is InlineFragment -> {
        val fragmentType = typeCondition?.name?.let { schema.getObjectType(it) } ?: type
        transform { builder ->
            builder.selectionSet(selectionSet.toPostGraphileSelectionSet(schema, fragmentType))
        }
    }
    is FragmentSpread -> error("PostGraphile subtree delegation requires Viaduct to inline fragment spreads")
    else -> error("Unsupported PostGraphile subtree selection: ${this::class.simpleName}")
}

private fun Field.toPostGraphileField(
    schema: GraphQLSchema,
    type: GraphQLObjectType,
): Field? {
    if (name == "__typename") return null
    if (!GeneratedJooqMetadata.isPostGraphileField(type.name, name)) {
        error("${type.name}.$name is not owned by the PostGraphile subtree")
    }
    val field = type.getFieldDefinition(name)
        ?: error("Unknown Viaduct field ${type.name}.$name")
    val childType = GraphQLTypeUtil.unwrapAll(field.type)
    val postGraphileName = GeneratedJooqMetadata.getPostGraphileFieldName(type.name, name)
    val transformedChildSelection =
        if (childType is GraphQLObjectType) selectionSet?.toPostGraphileSelectionSet(schema, childType) else null
    // Alias every field to its selection name so JsonConv receives keys it expects.
    val selectionName = alias ?: name

    return Field.newField(postGraphileName)
        .alias(selectionName.takeIf { it != postGraphileName })
        .arguments(arguments)
        .directives(directives)
        .selectionSet(transformedChildSelection)
        .build()
}

private fun GraphQLObjectType.implementsNode(): Boolean = interfaces.any { it.name == "Node" }

@Serializable
private data class GraphQLRequest(val query: String, val variables: JsonElement)
