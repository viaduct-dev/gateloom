package com.example.schema

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import org.w3c.dom.Document
import org.w3c.dom.Element

class HibernateSchemaModelWriter {
    fun write(
        model: HibernateSchemaModel,
        outputDirectory: File,
    ) {
        outputDirectory.deleteRecursively()
        val kotlinDirectory = outputDirectory.resolve("kotlin/${model.packageName.replace('.', '/')}")
        val resourcesDirectory = outputDirectory.resolve("resources/META-INF")
        kotlinDirectory.mkdirs()
        resourcesDirectory.mkdirs()

        for (enum in model.enums) {
            kotlinDirectory.resolve("${enum.className}.kt").writeText(renderEnum(model.packageName, enum))
        }
        for (entity in model.entities) {
            kotlinDirectory.resolve("${entity.className}.kt").writeText(renderEntity(model, entity))
        }

        writeXml(persistenceDocument(model), resourcesDirectory.resolve("persistence.xml"))
        writeXml(mappingDocument(model), resourcesDirectory.resolve("orm.xml"))
        resourcesDirectory.resolve("pg-graphql.sql").writeText(renderPgGraphqlMetadata(model))
        resourcesDirectory.resolve("persistent-tables.txt").writeText(
            model.entities.joinToString(separator = "\n", postfix = "\n") { it.tableName }
        )
    }

    fun renderEntity(
        model: HibernateSchemaModel,
        entity: HibernateEntity,
    ): String =
        buildString {
            appendLine("package ${model.packageName}")
            appendLine()
            appendLine("open class ${entity.className} {")
            for (attribute in entity.attributes) {
            val type = when (attribute) {
                is HibernateBasicAttribute -> attribute.kotlinType
                is HibernateToOneAttribute -> attribute.targetClassName
                is HibernateToManyAttribute -> "MutableList<${attribute.targetClassName}>"
            }
            val nullableType = if (attribute.nullable && attribute !is HibernateToManyAttribute) "$type?" else type
            val defaultValue = when {
                attribute is HibernateToManyAttribute -> "mutableListOf()"
                attribute.nullable -> "null"
                attribute is HibernateToOneAttribute -> "${attribute.targetClassName}()"
                attribute is HibernateBasicAttribute && attribute.enumClassName != null ->
                    "${attribute.enumClassName}.values().first()"
                type == "String" -> "\"\""
                type == "Boolean" -> "false"
                type in setOf("Byte", "Short", "Int", "Long") -> "0"
                type == "Double" -> "0.0"
                type == "java.util.UUID" -> "java.util.UUID(0, 0)"
                type == "java.time.LocalDate" -> "java.time.LocalDate.MIN"
                type == "java.time.LocalTime" -> "java.time.LocalTime.MIN"
                type == "java.time.OffsetDateTime" -> "java.time.OffsetDateTime.MIN"
                else -> error("No default value convention for $type")
            }
                appendLine()
                appendLine("    open var ${attribute.name}: $nullableType = $defaultValue")
            }
            appendLine("}")
        }

    private fun renderEnum(
        packageName: String,
        enum: HibernateEnum,
    ): String =
        """
            package $packageName

            enum class ${enum.className} {
                ${enum.values.joinToString(",\n    ")}
            }
        """.trimIndent() + "\n"

    private fun persistenceDocument(model: HibernateSchemaModel): Document {
        val document = newDocument()
        val persistence = document.createElementNS(PERSISTENCE_NS, "persistence").apply {
            setAttribute("version", "3.2")
        }
        document.appendChild(persistence)
        val unit = persistence.child("persistence-unit").apply {
            setAttribute("name", PERSISTENCE_UNIT)
            setAttribute("transaction-type", "RESOURCE_LOCAL")
        }
        unit.child("mapping-file").textContent = "META-INF/orm.xml"
        unit.child("exclude-unlisted-classes").textContent = "true"
        val properties = unit.child("properties")
        properties.child("property").apply {
            setAttribute("name", "hibernate.dialect")
            setAttribute("value", "org.hibernate.dialect.PostgreSQLDialect")
        }
        properties.child("property").apply {
            setAttribute("name", "hibernate.boot.allow_jdbc_metadata_access")
            setAttribute("value", "false")
        }
        for (entity in model.entities) {
            unit.child("class").textContent = "${model.packageName}.${entity.className}"
        }
        return document
    }

    private fun mappingDocument(model: HibernateSchemaModel): Document {
        val document = newDocument()
        val mappings = document.createElementNS(ORM_NS, "entity-mappings").apply {
            setAttribute("version", "3.2")
        }
        document.appendChild(mappings)
        val defaults = mappings.child("persistence-unit-metadata")
            .child("persistence-unit-defaults")
        defaults.child("schema").textContent = "public"
        defaults.child("access").textContent = "FIELD"

        for (entity in model.entities) {
            val entityElement = mappings.child("entity").apply {
                setAttribute("class", "${model.packageName}.${entity.className}")
                setAttribute("access", "FIELD")
                setAttribute("metadata-complete", "true")
            }
            entityElement.child("table").setAttribute("name", entity.tableName)
            val attributes = entityElement.child("attributes")
            for (attribute in entity.attributes) {
                when (attribute) {
                    is HibernateBasicAttribute -> writeBasicAttribute(attributes, entity, attribute)
                    is HibernateToOneAttribute -> {
                        val association = attributes.child("many-to-one").apply {
                            setAttribute("name", attribute.name)
                            setAttribute("target-entity", "${model.packageName}.${attribute.targetClassName}")
                            setAttribute("optional", attribute.nullable.toString())
                            setAttribute("fetch", "LAZY")
                        }
                        association.child("join-column").apply {
                            setAttribute("name", attribute.joinColumnName)
                            setAttribute("nullable", attribute.nullable.toString())
                        }
                    }
                    is HibernateToManyAttribute -> {
                        val association = attributes.child("one-to-many").apply {
                            setAttribute("name", attribute.name)
                            setAttribute("target-entity", "${model.packageName}.${attribute.targetClassName}")
                            setAttribute("fetch", "LAZY")
                            attribute.mappedBy?.let { setAttribute("mapped-by", it) }
                        }
                        if (attribute.mappedBy == null) {
                            association.child("join-column").apply {
                                setAttribute("name", attribute.joinColumnName)
                                setAttribute("nullable", "false")
                            }
                        }
                    }
                }
            }
        }
        return document
    }

    fun renderPgGraphqlMetadata(model: HibernateSchemaModel): String =
        buildString {
            appendLine("""COMMENT ON SCHEMA public IS E'@graphql({"inflect_names": true})';""")
            for (entity in model.entities.filter { it.generatedGlobalId }) {
                appendLine("ALTER TABLE public.${entity.tableName} DROP COLUMN id;")
                appendLine(
                    "ALTER TABLE public.${entity.tableName} ADD COLUMN id TEXT " +
                        "GENERATED ALWAYS AS (public.encode_global_id(" +
                        "'${entity.graphqlName}', _uuid_id::text)) STORED NOT NULL;"
                )
            }
            for (entity in model.entities) {
                appendLine(
                    """COMMENT ON TABLE public.${entity.tableName} IS E'@graphql({"name": "${entity.graphqlName}"})';"""
                )
                appendLine("ALTER TABLE public.${entity.tableName} ENABLE ROW LEVEL SECURITY;")
            }
            val relationshipNames = linkedMapOf<ConstraintColumn, MutableMap<String, String>>()
            for (entity in model.entities) {
                for (attribute in entity.attributes) {
                    when (attribute) {
                        is HibernateToOneAttribute -> relationshipNames
                            .getOrPut(
                                ConstraintColumn(entity.tableName, attribute.joinColumnName),
                                ::linkedMapOf,
                            )["foreign_name"] = attribute.name
                        is HibernateToManyAttribute -> {
                            val targetTable = model.entities
                                .single { it.className == attribute.targetClassName }
                                .tableName
                            relationshipNames
                                .getOrPut(
                                    ConstraintColumn(targetTable, attribute.joinColumnName),
                                    ::linkedMapOf,
                                )["local_name"] = attribute.name
                        }
                        is HibernateBasicAttribute -> Unit
                    }
                }
            }
            for ((constraint, names) in relationshipNames) {
                appendLine(graphqlConstraintComment(constraint, names))
            }
        }

    private fun graphqlConstraintComment(
        constraint: ConstraintColumn,
        names: Map<String, String>,
    ): String =
        """
        DO ${'$'}pg_graphql${'$'}
        DECLARE
          constraint_name text;
        BEGIN
          SELECT constraint_def.conname
            INTO constraint_name
            FROM pg_constraint constraint_def
            JOIN pg_attribute column_def
              ON column_def.attrelid = constraint_def.conrelid
             AND column_def.attnum = ANY (constraint_def.conkey)
           WHERE constraint_def.contype = 'f'
             AND constraint_def.conrelid = 'public.${constraint.tableName}'::regclass
             AND column_def.attname = '${constraint.columnName}'
           LIMIT 1;
          IF constraint_name IS NULL THEN
            RAISE EXCEPTION 'No foreign key found for public.${constraint.tableName}.${constraint.columnName}';
          END IF;
          EXECUTE format(
            'COMMENT ON CONSTRAINT %I ON public.${constraint.tableName} IS %L',
            constraint_name,
            '@graphql({${names.entries.joinToString(", ") { (name, value) -> "\"$name\": \"$value\"" }}})'
          );
        END
        ${'$'}pg_graphql${'$'};
        """.trimIndent()

    private data class ConstraintColumn(
        val tableName: String,
        val columnName: String,
    )

    private fun writeBasicAttribute(
        attributes: Element,
        entity: HibernateEntity,
        attribute: HibernateBasicAttribute,
    ) {
        val isPrimaryKey =
            attribute.name == "internalId" || (!entity.generatedGlobalId && attribute.name == "id")
        val element = attributes.child(if (isPrimaryKey) "id" else "basic").apply {
            setAttribute("name", attribute.name)
            if (!isPrimaryKey) setAttribute("optional", attribute.nullable.toString())
        }
        if (attribute.enumClassName != null) {
            element.child("enumerated").textContent = "STRING"
        }
        element.child("column").apply {
            setAttribute("name", attribute.columnName)
            setAttribute("nullable", attribute.nullable.toString())
            when {
                attribute.name == "internalId" -> {
                    setAttribute("column-definition", "uuid default gen_random_uuid()")
                }
                isPrimaryKey && attribute.kotlinType == "java.util.UUID" -> {
                    setAttribute("column-definition", "uuid default gen_random_uuid()")
                }
                entity.generatedGlobalId && attribute.name == "id" -> {
                    setAttribute("column-definition", "text")
                }
            }
            if (entity.generatedGlobalId && attribute.name == "id") {
                setAttribute("insertable", "false")
                setAttribute("updatable", "false")
            }
        }
    }

    private fun newDocument(): Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", "")
            setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema", "")
        }
        return factory.newDocumentBuilder().newDocument()
    }

    private fun writeXml(
        document: Document,
        destination: File,
    ) {
        val transformer = TransformerFactory.newInstance().apply {
            setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", "")
            setAttribute("http://javax.xml.XMLConstants/property/accessExternalStylesheet", "")
        }.newTransformer().apply {
            setOutputProperty(OutputKeys.INDENT, "yes")
            setOutputProperty(OutputKeys.ENCODING, "UTF-8")
            setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "2")
        }
        transformer.transform(DOMSource(document), StreamResult(destination))
    }

    private fun Element.child(name: String): Element =
        ownerDocument.createElementNS(namespaceURI, name).also(::appendChild)

    companion object {
        const val PERSISTENCE_UNIT = "gateloom-schema"
        private const val PERSISTENCE_NS = "https://jakarta.ee/xml/ns/persistence"
        private const val ORM_NS = "https://jakarta.ee/xml/ns/persistence/orm"
    }
}
