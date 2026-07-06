package com.example.crud

import graphql.language.*
import graphql.parser.Parser

/**
 * A column in a [DesiredTable]'s desired DDL shape.
 *
 * @param references the target table name, if this column is a foreign key (from @fk).
 */
data class DesiredColumn(
    val name: String,
    val dbType: String,
    val nullable: Boolean,
    val default: String?,
    val references: String?,
)

/** A table whose desired DDL is explicitly opted into via @table — never inferred from `id: ID!` alone. */
data class DesiredTable(
    val typeName: String,
    val tableName: String,
    val columns: List<DesiredColumn>,
)

/**
 * Default GraphQL-scalar -> Postgres type mapping, used when a field has no @column(dbType: "...")
 * override. Deliberately small — this is the directive contract for the schema-diff spike, not a
 * general-purpose type system. Anything not covered here must specify @column(dbType: "...").
 */
private val DEFAULT_DB_TYPE = mapOf(
    "ID" to "uuid",
    "String" to "text",
    "Boolean" to "boolean",
    "Int" to "integer",
    "Long" to "bigint",
    "Float" to "double precision",
    "Double" to "double precision",
)

/**
 * Parses @table-annotated object types into [DesiredTable]s describing the desired DDL shape.
 *
 * This is a deliberately separate, additive parser from [SchemaParser] — it does not touch
 * [SchemaParser]'s `hasNonNullIdField`-driven CrudType collection, and @table is a required,
 * explicit opt-in. A type with `id: ID!` but no @table is never treated as table-backed here,
 * unlike SchemaParser's structural inference (which conflates API/view shapes like
 * TenantAssetSummary with real tables — see the schema-diff spike design doc for why that's unsafe
 * for DDL generation specifically).
 */
class DesiredSchemaParser {
    fun parse(schemaContent: String): List<DesiredTable> {
        val document = Parser.parse(schemaContent)

        return document.definitions
            .filterIsInstance<ObjectTypeDefinition>()
            .mapNotNull { typeDef ->
                val tableDirective = typeDef.directives.firstOrNull { it.name == "table" } ?: return@mapNotNull null
                val explicitTableName = tableDirective.arguments
                    .firstOrNull { it.name == "name" }
                    ?.value?.let { (it as? StringValue)?.value }
                val tableName = explicitTableName ?: toTableName(typeDef.name)

                val columns = typeDef.fieldDefinitions.map { fd ->
                    val nonNull = fd.type is NonNullType
                    val leafType = unwrapToLeafName(fd.type)
                    val columnDirective = fd.directives.firstOrNull { it.name == "column" }
                    val fkDirective = fd.directives.firstOrNull { it.name == "fk" }

                    val explicitColumnName = columnDirective?.arguments
                        ?.firstOrNull { it.name == "name" }
                        ?.value?.let { (it as? StringValue)?.value }
                        ?: fkDirective?.arguments
                            ?.firstOrNull { it.name == "column" }
                            ?.value?.let { (it as? StringValue)?.value }
                    val columnName = explicitColumnName ?: toSnakeCase(fd.name)

                    val dbType = columnDirective?.arguments
                        ?.firstOrNull { it.name == "dbType" }
                        ?.value?.let { (it as? StringValue)?.value }
                        ?: DEFAULT_DB_TYPE[leafType]
                        ?: error(
                            "No default dbType mapping for GraphQL scalar '$leafType' on " +
                            "${typeDef.name}.${fd.name}. Add @column(dbType: \"...\") to specify it explicitly."
                        )

                    val default = columnDirective?.arguments
                        ?.firstOrNull { it.name == "default" }
                        ?.value?.let { (it as? StringValue)?.value }

                    val references = fkDirective?.arguments
                        ?.firstOrNull { it.name == "references" }
                        ?.value?.let { (it as? StringValue)?.value }

                    DesiredColumn(
                        name = columnName,
                        dbType = dbType,
                        nullable = !nonNull,
                        default = default,
                        references = references,
                    )
                }

                DesiredTable(typeName = typeDef.name, tableName = tableName, columns = columns)
            }
    }

    private fun unwrapToLeafName(type: Type<*>): String = when (type) {
        is NonNullType -> unwrapToLeafName(type.type)
        is ListType -> unwrapToLeafName(type.type)
        is TypeName -> type.name ?: error("TypeName has no name")
        else -> error("Unsupported field type: $type")
    }
}
