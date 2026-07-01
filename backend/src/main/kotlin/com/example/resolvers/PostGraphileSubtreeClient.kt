@file:OptIn(viaduct.apiannotations.InternalApi::class)

package com.example.resolvers

import graphql.schema.GraphQLList
import graphql.schema.GraphQLNonNull
import graphql.schema.GraphQLObjectType
import graphql.schema.GraphQLSchema
import graphql.schema.GraphQLType
import graphql.schema.GraphQLTypeUtil
import graphql.language.AstPrinter
import graphql.language.Field
import graphql.language.FragmentSpread
import graphql.language.InlineFragment
import graphql.language.Selection
import graphql.language.SelectionSet as GraphQLSelectionSet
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
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import viaduct.api.context.ExecutionContext
import viaduct.api.internal.InternalContext
import viaduct.api.internal.InternalSelectionSet
import viaduct.api.select.SelectionSet
import viaduct.api.types.CompositeOutput
import viaduct.apiannotations.InternalApi
import viaduct.engine.api.EngineObjectData
import viaduct.engine.api.EngineSelectionSet
import viaduct.engine.api.ResolvedEngineObjectData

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
        return response.toEngineObjectData(internalCtx, rootType, engineSelectionSet, subtree)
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
    subtree: PostGraphileSubtree,
): ResolvedEngineObjectData {
    val selections = selectionSet.selections()
        .filter { it.fieldName != "__typename" }
    val duplicatedFields = selections
        .groupBy { it.fieldName }
        .filterValues { it.size > 1 }
        .keys
    if (duplicatedFields.isNotEmpty()) {
        error("PostGraphile subtree cannot materialize duplicated aliased fields yet: ${duplicatedFields.joinToString()}")
    }
    val selectionsByField = selections.associateBy { it.fieldName }
    val fieldNames = (type.requiredPostGraphileFields() + selectionsByField.keys).toList()
    val values = mutableMapOf<String, Any?>()

    for (fieldName in fieldNames) {
        if (!GeneratedJooqMetadata.isPostGraphileField(type.name, fieldName)) {
            error("${type.name}.$fieldName is not owned by the PostGraphile subtree")
        }
        val field = type.getFieldDefinition(fieldName)
            ?: error("Unknown Viaduct field ${type.name}.$fieldName")
        val postGraphileName = GeneratedJooqMetadata.getPostGraphileFieldName(type.name, fieldName)
        val selection = selectionsByField[fieldName]
        val responseKey = selection
            ?.takeIf { it.selectionName != it.fieldName }
            ?.selectionName
            ?: postGraphileName
        val jsonValue = this[responseKey]
            ?: error("PostGraphile response missing field '$responseKey' for ${type.name}.$fieldName")
        val childSelection = selection?.takeIf { GraphQLTypeUtil.unwrapAll(field.type) is GraphQLObjectType }?.let {
            selectionSet.selectionSetForSelection(it.typeCondition ?: type.name, it.selectionName)
        }
        values[fieldName] = jsonValue.toEngineValue(ctx, type, field.name, field.type, childSelection, subtree)
    }

    return ResolvedEngineObjectData(type, values)
}

private fun JsonElement.toEngineValue(
    ctx: InternalContext,
    parentType: GraphQLObjectType,
    fieldName: String,
    graphQLType: GraphQLType,
    childSelection: EngineSelectionSet?,
    subtree: PostGraphileSubtree,
): Any? = when {
    this is JsonNull -> null
    graphQLType is GraphQLNonNull -> toEngineValue(ctx, parentType, fieldName, graphQLType.wrappedType, childSelection, subtree)
    graphQLType is GraphQLList -> (this as JsonArray).map {
        it.toEngineValue(ctx, parentType, fieldName, graphQLType.wrappedType, childSelection, subtree)
    }
    GraphQLTypeUtil.unwrapAll(graphQLType) is GraphQLObjectType -> {
        val objectType = GraphQLTypeUtil.unwrapAll(graphQLType) as GraphQLObjectType
        val selectionSet = childSelection
            ?: error("Missing child selection for ${parentType.name}.$fieldName")
        jsonObject.toEngineObjectData(ctx, objectType, selectionSet, subtree)
    }
    this is JsonPrimitive -> {
        val scalar = toKotlinScalar()
        if (fieldName == "id" && parentType.implementsNode() && scalar is String) {
            ctx.globalIDCodec.serialize(parentType.name, scalar)
        } else {
            scalar
        }
    }
    else -> this.toString()
}

private fun JsonPrimitive.toKotlinScalar(): Any? =
    booleanOrNull ?: longOrNull ?: doubleOrNull ?: contentOrNull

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

    return Field.newField(postGraphileName)
        .alias(alias)
        .arguments(arguments)
        .directives(directives)
        .selectionSet(transformedChildSelection)
        .build()
}

private fun GraphQLObjectType.requiredPostGraphileFields(): Set<String> =
    if (implementsNode()) setOf("id") else emptySet()

private fun GraphQLObjectType.implementsNode(): Boolean = interfaces.any { it.name == "Node" }

@Serializable
private data class GraphQLRequest(val query: String, val variables: JsonElement)
