package com.example.schema

import graphql.language.NonNullType
import graphql.language.ObjectTypeDefinition
import graphql.language.Type
import graphql.language.TypeName
import graphql.parser.Parser
import java.io.File

fun discoverPersistentTypeNames(schemaFiles: List<File>): Set<String> {
    val regularTypes = linkedSetOf<String>()
    val notableTypes = linkedSetOf<String>()

    for (schemaFile in schemaFiles) {
        val destination = if (schemaFile.name.endsWith(".notable.graphqls")) {
            notableTypes
        } else {
            regularTypes
        }
        Parser.parse(schemaFile.readText()).definitions
            .filterIsInstance<ObjectTypeDefinition>()
            .filter(::hasIdField)
            .mapTo(destination) { it.name }
    }

    val conflictingTypes = regularTypes intersect notableTypes
    require(conflictingTypes.isEmpty()) {
        "GraphQL types cannot be defined in both persistent and notable files: " +
            conflictingTypes.sorted().joinToString()
    }
    return regularTypes
}

private fun hasIdField(type: ObjectTypeDefinition): Boolean =
    type.fieldDefinitions.any { field ->
        field.name == "id" && field.type.baseTypeName() == "ID"
    }

private fun Type<*>.baseTypeName(): String =
    when (this) {
        is NonNullType -> type.baseTypeName()
        is TypeName -> requireNotNull(name)
        else -> error("An entity id must be a scalar ID, but found $this")
    }
