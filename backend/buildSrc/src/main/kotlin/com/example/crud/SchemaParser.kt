package com.example.crud

import graphql.language.*
import graphql.parser.Parser

/**
 * Represents a field on a table type (simple scalar or ID field).
 */
data class CrudField(
    val name: String,
    val typeName: String,
    val nullable: Boolean,
)

/**
 * Represents a table type parsed from the schema (non-root object type).
 * tableName defaults to the snake_case plural of name, overridden by @table(name: "...").
 */
data class CrudType(
    val name: String,
    val fields: List<CrudField>,
    val tableName: String,
)

/**
 * Represents a root query or mutation operation that targets a known table type.
 */
data class CrudOperation(
    val operationKind: OperationKind,  // QUERY or MUTATION
    val fieldName: String,             // e.g. "getNote", "getNotes", "createNote"
    val returnType: String,            // e.g. "Note"
    val returnNullable: Boolean,       // whether the return type itself is nullable
    val isList: Boolean,               // true when the return type is wrapped in ListType
    val inputType: String?,            // e.g. "CreateNoteInput" for mutations
    val idArgName: String?,            // e.g. "id" for single-fetch queries
)

enum class OperationKind { QUERY, MUTATION }

/**
 * Represents a field on a non-root object type that should have its own resolver
 * because it returns another known table type (or a list thereof).
 */
data class CrudFieldResolver(
    val parentType: String,     // e.g. "Note"
    val fieldName: String,      // e.g. "comments"
    val returnType: String,     // e.g. "NoteComment"
    val isList: Boolean,
    val returnNullable: Boolean,
    val fkColumn: String,       // FK column in the child table, e.g. "note_id"
)

/**
 * The full parsed result of a schema file.
 */
data class ParsedSchema(
    val types: List<CrudType>,
    val operations: List<CrudOperation>,
    val fieldResolvers: List<CrudFieldResolver>,
    val postGraphileFields: List<PostGraphileField>,
    val subtreeTypes: Set<String>,
)

data class PostGraphileField(
    val typeName: String,
    val fieldName: String,
    val postGraphileName: String,
)

private val ROOT_TYPES = setOf("Query", "Mutation", "Subscription")

/** Scalar / built-in types we treat as simple leaf fields, not relation types. */
private val SCALAR_TYPES = setOf(
    "String", "Boolean", "Int", "Float", "ID",
    "Long", "Double", "BigDecimal",
)

/**
 * Unwrap NonNullType / ListType wrappers and return the leaf named type,
 * along with nullability of the outermost wrapper and whether a ListType was present.
 */
private data class UnwrappedType(
    val name: String,
    val nullable: Boolean,
    val isList: Boolean,
)

private fun unwrapType(type: Type<*>): UnwrappedType {
    return when (type) {
        is NonNullType -> {
            val inner = unwrapInner(type.type)
            UnwrappedType(inner.name, nullable = false, isList = inner.isList)
        }
        is ListType -> {
            val inner = unwrapInner(type.type)
            UnwrappedType(inner.name, nullable = true, isList = true)
        }
        is TypeName -> UnwrappedType(type.name ?: error("TypeName has no name"), nullable = true, isList = false)
        else -> throw IllegalArgumentException("Unknown type wrapper: $type")
    }
}

/** Walk through wrappers to find the base name and whether there's a list. */
private data class InnerResult(val name: String, val isList: Boolean)

private fun unwrapInner(type: Type<*>): InnerResult {
    return when (type) {
        is NonNullType -> unwrapInner(type.type)
        is ListType -> {
            val deeper = unwrapInner(type.type)
            InnerResult(deeper.name, isList = true)
        }
        is TypeName -> InnerResult(type.name ?: error("TypeName has no name"), isList = false)
        else -> throw IllegalArgumentException("Unknown type: $type")
    }
}

private val ACRONYM_NORMALIZATIONS = listOf(
    Regex("GitHub") to "Github",
    Regex("GraphQL") to "Graphql",
)

/**
 * Convert a PascalCase type name to snake_case.
 * e.g. "DiscordServer" -> "discord_server", "GitHubTeam" -> "github_team"
 */
fun toSnakeCase(name: String): String {
    var normalized = name
    for ((pattern, replacement) in ACRONYM_NORMALIZATIONS) {
        normalized = normalized.replace(pattern, replacement)
    }
    return normalized
        .replace(Regex("([A-Z]+)([A-Z][a-z])"), "$1_$2")
        .replace(Regex("([a-z0-9])([A-Z])"), "$1_$2")
        .lowercase()
}

/**
 * Pluralize a snake_case table name using simple English rules.
 * e.g. "identity" -> "identities", "policy" -> "policies", "person" -> "persons"
 */
fun toTableName(typeName: String): String {
    val snake = toSnakeCase(typeName)
    return when {
        snake.endsWith("_identity") || snake == "identity" ->
            snake.dropLast("identity".length) + "identities"
        snake.endsWith("icy") ->
            snake.dropLast(1) + "ies"
        snake.endsWith("y") && !snake.endsWith("ay") && !snake.endsWith("ey") &&
            !snake.endsWith("iy") && !snake.endsWith("oy") && !snake.endsWith("uy") ->
            snake.dropLast(1) + "ies"
        snake.endsWith("s") || snake.endsWith("x") || snake.endsWith("z") ->
            snake + "es"
        else -> snake + "s"
    }
}

/**
 * Parse a .graphqls file and extract CRUD-relevant information.
 *
 * Rules:
 *  - Non-root object types (not Query/Mutation/Subscription) without a @scope directive
 *    or with known table-like structure become CrudTypes.
 *  - Root Query/Mutation fields that return a known table type produce CrudOperations.
 *  - Fields on non-root types that return another known table type produce CrudFieldResolvers only
 *    when explicitly marked with @crudResolver.
 *  - The @fk(column: "...") directive on a field overrides the default FK column name.
 */
private fun hasNonNullIdField(typeDef: ObjectTypeDefinition): Boolean =
    typeDef.fieldDefinitions.any { fd ->
        fd.name == "id" && fd.type is NonNullType &&
            (fd.type as NonNullType).type.let { it is TypeName && it.name == "ID" }
    }

private fun hasResolverDirective(field: FieldDefinition): Boolean =
    field.directives.any { it.name == "resolver" }

/**
 * Walk every type reachable from [typeName] through field return types (skipping scalars/enums
 * and types not present in [objectTypeMap], e.g. built-in/interface-only types) and fail if any
 * reachable field has an @resolver directive. [visited] guards against revisiting a type already
 * on the current path — @subtree graphs are commonly cyclic, e.g. Group -> ExternalGroupAccess
 * -> Group.
 */
private fun validateNoReachableResolvers(
    typeName: String,
    objectTypeMap: Map<String, ObjectTypeDefinition>,
    path: List<String>,
    visited: MutableSet<String> = mutableSetOf(),
) {
    if (!visited.add(typeName)) return
    val typeDef = objectTypeMap[typeName] ?: return

    for (fd in typeDef.fieldDefinitions) {
        if (hasResolverDirective(fd)) {
            val fieldPath = (path + fd.name).joinToString(".")
            error(
                "@subtree type '${path.first()}' transitively reaches '$fieldPath', which is " +
                "annotated with @resolver. @subtree types are served entirely by PostGraphile in " +
                "a single fragment, so every field reachable from them — directly or through " +
                "other types — must be resolvable by PostGraphile. Either remove @resolver from " +
                "'$fieldPath' or remove @subtree from '${path.first()}'."
            )
        }
        val returnTypeName = unwrapType(fd.type).name
        if (returnTypeName in objectTypeMap) {
            validateNoReachableResolvers(returnTypeName, objectTypeMap, path + fd.name, visited)
        }
    }
}

class SchemaParser {

    fun parse(schemaContent: String): ParsedSchema {
        val document = Parser.parse(schemaContent)

        // 1. Collect non-root object types that have id: ID! (table types)
        val objectTypeMap = mutableMapOf<String, ObjectTypeDefinition>()
        val typeMap = mutableMapOf<String, ObjectTypeDefinition>()
        for (def in document.definitions) {
            if (def is ObjectTypeDefinition && def.name !in ROOT_TYPES) {
                objectTypeMap[def.name] = def
                if (hasNonNullIdField(def)) {
                    typeMap[def.name] = def
                }
            }
        }

        // 2. Build CrudType list — only scalar/ID leaf fields
        val crudTypes = typeMap.values.map { typeDef ->
            val fields = typeDef.fieldDefinitions
                .filter { fd ->
                    val unwrapped = unwrapType(fd.type)
                    unwrapped.name in SCALAR_TYPES
                }
                .map { fd ->
                    val unwrapped = unwrapType(fd.type)
                    CrudField(
                        name = fd.name,
                        typeName = unwrapped.name,
                        nullable = unwrapped.nullable,
                    )
                }
            CrudType(
                name = typeDef.name,
                fields = fields,
                tableName = toTableName(typeDef.name),
            )
        }

        val tableTypeNames = typeMap.keys.toSet()
        val collectionNodeTypes = objectTypeMap.mapValues { (_, typeDef) ->
            typeDef.fieldDefinitions
                .firstOrNull { it.name == "nodes" }
                ?.let { unwrapType(it.type).name }
                ?.takeIf { it in tableTypeNames }
        }.filterValues { it != null }

        // 3. Collect CrudOperations from Query / Mutation extension types
        //    Skip fields with @resolver — those have hand-written resolvers.
        val operations = mutableListOf<CrudOperation>()
        for (def in document.definitions) {
            if (def !is ObjectTypeExtensionDefinition) continue
            val operationKind = when (def.name) {
                "Query" -> OperationKind.QUERY
                "Mutation" -> OperationKind.MUTATION
                else -> continue
            }

            for (field in def.fieldDefinitions) {
                if (hasResolverDirective(field)) continue
                val unwrapped = unwrapType(field.type)
                if (unwrapped.name !in tableTypeNames) continue

                val inputType = field.inputValueDefinitions
                    .firstOrNull { it.name == "input" }
                    ?.let { unwrapType(it.type).name }

                val idArgName = field.inputValueDefinitions
                    .firstOrNull { it.name == "id" }
                    ?.name

                operations += CrudOperation(
                    operationKind = operationKind,
                    fieldName = field.name,
                    returnType = unwrapped.name,
                    returnNullable = unwrapped.nullable,
                    isList = unwrapped.isList,
                    inputType = inputType,
                    idArgName = idArgName,
                )
            }
        }

        // 4. Collect opt-in CrudFieldResolvers from non-root types.
        val fieldResolvers = mutableListOf<CrudFieldResolver>()
        for (typeDef in typeMap.values) {
            for (fd in typeDef.fieldDefinitions) {
                if (hasResolverDirective(fd) || fd.directives.none { it.name == "crudResolver" }) continue
                val unwrapped = unwrapType(fd.type)
                if (unwrapped.name !in tableTypeNames) continue

                val fkColumn = fd.directives
                    .firstOrNull { it.name == "fk" }
                    ?.arguments
                    ?.firstOrNull { it.name == "column" }
                    ?.value
                    ?.let { (it as? StringValue)?.value }
                    ?: "${toSnakeCase(typeDef.name)}_id"

                fieldResolvers += CrudFieldResolver(
                    parentType = typeDef.name,
                    fieldName = fd.name,
                    returnType = unwrapped.name,
                    isList = unwrapped.isList,
                    returnNullable = unwrapped.nullable,
                    fkColumn = fkColumn,
                )
            }
        }

        // Collect @subtree-annotated types and validate that no @resolver field is reachable
        // from them. A @subtree type is served entirely by PostGraphile in one round-trip, so
        // any field that requires a hand-written Viaduct resolver — whether on the @subtree
        // type itself or on any type reachable through its fields — would silently break: the
        // forwarded fragment would ask PostGraphile for a field it doesn't know how to resolve.
        val subtreeTypes = objectTypeMap.values
            .filter { typeDef -> typeDef.directives.any { it.name == "subtree" } }
            .map { it.name }
            .toSet()

        for (rootTypeName in subtreeTypes) {
            validateNoReachableResolvers(rootTypeName, objectTypeMap, path = listOf(rootTypeName))
        }

        return ParsedSchema(
            types = crudTypes,
            operations = operations,
            fieldResolvers = fieldResolvers,
            postGraphileFields = postGraphileFields(objectTypeMap, tableTypeNames, collectionNodeTypes),
            subtreeTypes = subtreeTypes,
        )
    }

    /**
     * pg_graphql's default relation field names (unlike PostGraphile's `xByYId` pattern):
     *  - forward (many-to-one, on the child): the FK column name with its `_id` suffix
     *    dropped, camelCased — e.g. `group_id` -> `group`, `tenant_asset_id` -> `tenantAsset`.
     *  - reverse (one-to-many, on the parent): the child table's plural name with `Collection`
     *    appended, camelCased — e.g. `group_members` -> `groupMembersCollection`.
     * These are computed here (rather than derived from a live schema) so the generator can
     * detect exactly which fields need an explicit @graphql FK-constraint rename.
     */
    private fun postGraphileFields(
        objectTypeMap: Map<String, ObjectTypeDefinition>,
        tableTypeNames: Set<String>,
        collectionNodeTypes: Map<String, String?>,
    ): List<PostGraphileField> {
        val objectTypeNames = objectTypeMap.keys
        return objectTypeMap.values.flatMap { typeDef ->
            typeDef.fieldDefinitions.mapNotNull { fd ->
                if (hasResolverDirective(fd)) {
                    return@mapNotNull null
                }
                val unwrapped = unwrapType(fd.type)
                val postGraphileName = when {
                    unwrapped.name !in objectTypeNames -> fd.name
                    typeDef.name in collectionNodeTypes && fd.name == "nodes" -> fd.name
                    unwrapped.name in tableTypeNames -> forwardRelationDefaultName(fd.name)
                    unwrapped.name in collectionNodeTypes ->
                        reverseRelationDefaultName(
                            childTypeName = collectionNodeTypes.getValue(unwrapped.name)
                                ?: return@mapNotNull null,
                        )
                    else -> return@mapNotNull null
                }
                PostGraphileField(typeDef.name, fd.name, postGraphileName)
            }
        }
    }

    /** Forward relation default: the FK column name (== Viaduct field name, by convention) minus `_id`. */
    private fun forwardRelationDefaultName(fieldName: String): String = fieldName

    /** Reverse relation default: `<childTableCamelCase>Collection`. */
    private fun reverseRelationDefaultName(childTypeName: String): String =
        "${toLowerCamelCase(toTableName(childTypeName))}Collection"

    private fun toPascalCase(snakeCase: String): String =
        snakeCase.split("_").joinToString("") { part -> part.replaceFirstChar { it.uppercaseChar() } }

    private fun toLowerCamelCase(snakeCase: String): String =
        toPascalCase(snakeCase).replaceFirstChar { it.lowercaseChar() }
}
