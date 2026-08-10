package com.example.schema

import viaduct.graphql.schema.ViaductSchema

data class HibernateSchemaModel(
    val packageName: String,
    val entities: List<HibernateEntity>,
    val enums: List<HibernateEnum>,
)

data class HibernateEntity(
    val graphqlName: String,
    val className: String,
    val tableName: String,
    val generatedGlobalId: Boolean,
    val attributes: List<HibernateAttribute>,
)

data class HibernateEnum(
    val graphqlName: String,
    val className: String,
    val values: List<String>,
)

sealed interface HibernateAttribute {
    val name: String
    val nullable: Boolean
}

data class HibernateBasicAttribute(
    override val name: String,
    override val nullable: Boolean,
    val kotlinType: String,
    val columnName: String,
    val enumClassName: String? = null,
) : HibernateAttribute

data class HibernateToOneAttribute(
    override val name: String,
    override val nullable: Boolean,
    val targetClassName: String,
    val joinColumnName: String,
) : HibernateAttribute

data class HibernateToManyAttribute(
    override val name: String,
    override val nullable: Boolean,
    val targetClassName: String,
    val joinColumnName: String,
    val mappedBy: String?,
) : HibernateAttribute

class HibernateSchemaModelBuilder(
    private val packageName: String,
) {
    fun build(
        schema: ViaductSchema,
        includedTypeNames: Set<String>,
    ): HibernateSchemaModel {
        val includedObjects = includedTypeNames.associateWith { typeName ->
            schema.types[typeName] as? ViaductSchema.Object
                ?: error("Hibernate schema type '$typeName' is not a GraphQL object")
        }
        val generatedGlobalIdByType = includedObjects.mapValues { (_, type) ->
            type.supers.any { it.name == "Node" } && type.hasAppliedDirective("subtree")
        }
        val generatedEnums = linkedMapOf<String, HibernateEnum>()

        val entities = includedObjects.values
            .sortedBy { it.name }
            .map { type ->
                val generatedGlobalId = generatedGlobalIdByType.getValue(type.name)
                val relationships = type.fields.associateWith { relationshipTarget(it, includedObjects) }
                validateNoScalarRelationshipIds(type, relationships)
                validateUnidirectionalCollections(type, relationships)
                val attributes = buildList {
                    if (generatedGlobalId) {
                        add(
                            HibernateBasicAttribute(
                                name = "internalId",
                                nullable = false,
                                kotlinType = "java.util.UUID",
                                columnName = "_uuid_id",
                            )
                        )
                    }

                    for (field in type.fields) {
                        val relationship = relationships.getValue(field)
                        if (relationship != null) {
                            val targetClassName = "${relationship.targetName}Entity"
                            if (relationship.collection) {
                                val collectionMapping = collectionMapping(
                                    source = type,
                                    target = includedObjects.getValue(relationship.targetName),
                                    includedObjects = includedObjects,
                                )
                                add(
                                    HibernateToManyAttribute(
                                        name = field.name,
                                        nullable = field.type.isNullable,
                                        targetClassName = targetClassName,
                                        joinColumnName = collectionMapping.joinColumnName,
                                        mappedBy = collectionMapping.mappedBy,
                                    )
                                )
                            } else {
                                add(
                                    HibernateToOneAttribute(
                                        name = field.name,
                                        nullable = field.type.isNullable,
                                        targetClassName = targetClassName,
                                        joinColumnName = "${toSnakeCase(field.name)}_id",
                                    )
                                )
                            }
                            continue
                        }

                        if (field.hasAppliedDirective("resolver")) continue
                        if (field.name == "id") {
                            add(
                                HibernateBasicAttribute(
                                    name = "id",
                                    nullable = field.type.isNullable,
                                    kotlinType = if (generatedGlobalId) "String" else "java.util.UUID",
                                    columnName = "id",
                                )
                            )
                            continue
                        }
                        val baseType = field.type.baseTypeDef
                        val basicType = basicKotlinType(baseType)
                        require(basicType != null && !field.type.isList) {
                            "Persistent field ${type.name}.${field.name} cannot be represented by the " +
                                "default Hibernate conventions. Move a resolver-only type to a " +
                                "*.notable.graphqls file or model the relationship explicitly."
                        }
                        val enumClassName = if (baseType is ViaductSchema.Enum) {
                            "${baseType.name}Value".also { className ->
                                generatedEnums.putIfAbsent(
                                    baseType.name,
                                    HibernateEnum(
                                        graphqlName = baseType.name,
                                        className = className,
                                        values = baseType.values.map { it.name },
                                    )
                                )
                            }
                        } else {
                            null
                        }
                        add(
                            HibernateBasicAttribute(
                                name = field.name,
                                nullable = field.type.isNullable,
                                kotlinType = enumClassName ?: basicType,
                                columnName = toSnakeCase(field.name),
                                enumClassName = enumClassName,
                            )
                        )
                    }
                }

                HibernateEntity(
                    graphqlName = type.name,
                    className = "${type.name}Entity",
                    tableName = toTableName(type.name),
                    generatedGlobalId = generatedGlobalId,
                    attributes = attributes,
                )
            }

        return HibernateSchemaModel(
            packageName = packageName,
            entities = entities,
            enums = generatedEnums.values.sortedBy { it.graphqlName },
        )
    }

    private fun relationshipTarget(
        field: ViaductSchema.Field,
        includedObjects: Map<String, ViaductSchema.Object>,
    ): RelationshipTarget? {
        val baseType = field.type.baseTypeDef as? ViaductSchema.Object ?: return null
        if (baseType.name in includedObjects) {
            return RelationshipTarget(baseType.name, field.type.isList)
        }

        val nodesField = baseType.fields.singleOrNull { it.name == "nodes" } ?: return null
        val nodeType = nodesField.type.baseTypeDef as? ViaductSchema.Object ?: return null
        return nodeType.name
            .takeIf { it in includedObjects }
            ?.let { RelationshipTarget(it, collection = true) }
    }

    private fun collectionMapping(
        source: ViaductSchema.Object,
        target: ViaductSchema.Object,
        includedObjects: Map<String, ViaductSchema.Object>,
    ): CollectionMapping {
        val inverseFields = target.fields.filter { field ->
            relationshipTarget(field, includedObjects)?.let {
                !it.collection && it.targetName == source.name
            } == true
        }
        require(inverseFields.size <= 1) {
            "Relationship ${source.name} -> ${target.name} is ambiguous because " +
                "${target.name} has multiple references back to ${source.name}: " +
                inverseFields.joinToString { it.name }
        }
        val inverseField = inverseFields.singleOrNull()
        return CollectionMapping(
            joinColumnName = inverseField?.let { "${toSnakeCase(it.name)}_id" }
                ?: "${toSnakeCase(source.name)}_id",
            mappedBy = inverseField?.name,
        )
    }

    private fun validateUnidirectionalCollections(
        source: ViaductSchema.Object,
        relationships: Map<ViaductSchema.Field, RelationshipTarget?>,
    ) {
        val duplicateTargets = relationships
            .filterValues { it?.collection == true }
            .entries
            .groupBy { it.value!!.targetName }
            .filterValues { it.size > 1 }
        require(duplicateTargets.isEmpty()) {
            "Persistent type ${source.name} has multiple collection relationships to the same " +
                "target without enough GraphQL information to choose distinct foreign keys: " +
                duplicateTargets.values.flatten().joinToString { it.key.name }
        }
    }

    private fun validateNoScalarRelationshipIds(
        source: ViaductSchema.Object,
        relationships: Map<ViaductSchema.Field, RelationshipTarget?>,
    ) {
        val fieldNames = source.fields.mapTo(linkedSetOf()) { it.name }
        val shadowedRelationships = relationships
            .filterValues { it != null && !it.collection }
            .keys
            .filter { "${it.name}Id" in fieldNames }
        require(shadowedRelationships.isEmpty()) {
            "Persistent type ${source.name} represents the same relationship as both an object " +
                "and a scalar ID: " +
                shadowedRelationships.joinToString { "${it.name}/${it.name}Id" } +
                ". Keep the object relationship in GraphQL and remove its scalar ID shadow."
        }
    }

    private fun basicKotlinType(type: ViaductSchema.TypeDef): String? =
        when (type) {
            is ViaductSchema.Enum -> type.name
            is ViaductSchema.Scalar -> when (type.name) {
                "String" -> "String"
                "ID" -> "java.util.UUID"
                "Date" -> "java.time.LocalDate"
                "DateTime" -> "java.time.OffsetDateTime"
                "Time" -> "java.time.LocalTime"
                "Boolean" -> "Boolean"
                "Byte" -> "Byte"
                "Short" -> "Short"
                "Int" -> "Int"
                "Long" -> "Long"
                "Float", "Double" -> "Double"
                else -> null
            }
            else -> null
        }

    private data class RelationshipTarget(
        val targetName: String,
        val collection: Boolean,
    )

    private data class CollectionMapping(
        val joinColumnName: String,
        val mappedBy: String?,
    )
}
