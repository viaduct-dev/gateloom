package com.example

import dev.viaduct.persistence.hibernate.HibernateMetadataBootstrap
import dev.viaduct.persistence.hibernate.HibernateMetadataConfiguration
import dev.viaduct.persistence.hibernate.HibernateMetadataCustomizer
import dev.viaduct.persistence.hibernate.HibernateSchemaModelWriter
import dev.viaduct.persistence.hibernate.ViaductPhysicalNamingStrategy
import dev.viaduct.persistence.hibernate.ViaductImplicitNamingStrategy
import dev.viaduct.persistence.liquibase.ViaductHibernateDatabase
import dev.viaduct.persistence.model.PersistenceModelBuilder
import dev.viaduct.persistence.model.PersistenceModelPolicy
import dev.viaduct.persistence.model.PersistenceToManyAttribute
import dev.viaduct.persistence.model.PersistenceToOneAttribute
import dev.viaduct.persistence.model.discoverPersistentTypeNames
import dev.viaduct.persistence.model.validatePgGraphqlDbs
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import liquibase.database.DatabaseFactory
import liquibase.ext.hibernate.database.HibernateDatabase
import liquibase.resource.ClassLoaderResourceAccessor
import org.hibernate.boot.MetadataBuilder
import org.hibernate.boot.Metadata
import org.hibernate.boot.model.naming.Identifier
import org.hibernate.engine.jdbc.env.spi.JdbcEnvironment
import viaduct.codegen.SchemaAnalysis
import viaduct.graphql.schema.ViaductSchema
import viaduct.graphql.schema.graphqljava.extensions.ViaductSchemaFactory

class HibernateSchemaModelTest : FunSpec({
    val schema = ViaductSchemaFactory.fromTypeDefinitionRegistry(
        """
        directive @resolver on FIELD_DEFINITION
        directive @db on OBJECT

        interface Node {
          id: ID!
        }

        type Query {
          group: Group
        }

        type Group implements Node @db {
          id: ID!
          name: String!
          members: GroupMemberCollection!
          computed: String! @resolver
        }

        type GroupMemberCollection @db {
          nodes: [GroupMember!]!
        }

        type GroupMember @db {
          id: ID!
          person: Person! @resolver
        }

        type Person implements Node @db {
          id: ID!
          displayName: String
        }
        """.trimIndent()
    )

    val model = PersistenceModelBuilder().build(
        schema,
        setOf("Group", "GroupMember", "Person"),
        policy = PersistenceModelPolicy(unidirectionalTargetForeignKeyFields = setOf("Group.members")),
    )

    test("uses Viaduct object relationships and excludes resolver-owned fields") {
        val group = model.entities.single { it.graphqlName == "Group" }
        group.attributes.map { it.name } shouldContainExactly
            listOf("internalId", "id", "name", "members")

        group.attributes.single { it.name == "members" } shouldBe
            PersistenceToManyAttribute(
                name = "members",
                nullable = false,
                targetTypeName = "GroupMember",
                inverseFieldName = null,
            )

        val membership = model.entities.single { it.graphqlName == "GroupMember" }
        membership.attributes.single { it.name == "person" } shouldBe
            PersistenceToOneAttribute(
                name = "person",
                nullable = false,
                targetTypeName = "Person",
            )
    }

    test("renders plain entity classes without persistence annotations") {
        val group = model.entities.single { it.graphqlName == "Group" }
        val source = HibernateSchemaModelWriter().renderEntity(
            entity = group,
            packageName = "com.example.schema.model",
        )

        source.contains("@Entity") shouldBe false
        source.contains("@OneToMany") shouldBe false
        source.contains("open class GroupEntity") shouldBe true
        source.contains("MutableList<GroupMemberEntity>") shouldBe true
    }

    test("writes directed relationships to standard JPA XML") {
        val outputDirectory = Files.createTempDirectory("hibernate-schema-model").toFile()
        try {
            HibernateSchemaModelWriter().write(
                model = model,
                outputDirectory = outputDirectory,
                packageName = "com.example.schema.model",
            )
            val mappingFile = outputDirectory.resolve("resources/META-INF/orm.xml")
            val document = DocumentBuilderFactory.newInstance()
                .newDocumentBuilder()
                .parse(mappingFile)

            val joinColumns = document.getElementsByTagName("join-column")
            (0 until joinColumns.length)
                .map { joinColumns.item(it).attributes.getNamedItem("name").nodeValue }
                .toSet() shouldBe setOf("groupId", "personId")
            mappingFile.readText() shouldContain "column-definition=\"text\""
            mappingFile.readText().contains("table name=\"groups\"") shouldBe false
            outputDirectory.resolve("resources/META-INF/viaduct-persistence-model.tsv").exists() shouldBe false
        } finally {
            outputDirectory.deleteRecursively()
        }
    }

    test("copies a complete replacement orm.xml without merging generated mappings") {
        val outputDirectory = Files.createTempDirectory("hibernate-replacement-mapping").toFile()
        val replacement = outputDirectory.resolve("replacement.xml").apply {
            writeText(
                """
                <entity-mappings xmlns="https://jakarta.ee/xml/ns/persistence/orm" version="3.2">
                  <description>consumer-owned complete replacement</description>
                </entity-mappings>
                """.trimIndent()
            )
        }
        try {
            HibernateSchemaModelWriter().write(
                model = model,
                outputDirectory = outputDirectory.resolve("generated"),
                packageName = "com.example.schema.model",
                replacementOrmXml = replacement,
            )

            outputDirectory.resolve("generated/resources/META-INF/orm.xml").readText() shouldBe
                replacement.readText()
        } finally {
            outputDirectory.deleteRecursively()
        }
    }

    test("discovers persistent types and excludes notable files") {
        val schemaDirectory = Files.createTempDirectory("persistent-type-discovery").toFile()
        try {
            val persistent = schemaDirectory.resolve("Local.graphqls").apply {
                writeText("interface Node { id: ID! }\ntype LocalRecord implements Node { id: ID!, name: String! }")
            }
            val external = schemaDirectory.resolve("Provider.notable.graphqls").apply {
                writeText("type ProviderRecord { id: ID!, name: String! }")
            }
            val schemaFiles = listOf(persistent, external)

            discoverPersistentTypeNames(
                schemaFiles,
                ViaductSchemaFactory.fromTypeDefinitionRegistry(schemaFiles),
            ) shouldBe setOf("LocalRecord")
        } finally {
            schemaDirectory.deleteRecursively()
        }
    }

    test("rejects every extension declared in a notable file") {
        val schemaDirectory = Files.createTempDirectory("notable-extension").toFile()
        try {
            val notable = schemaDirectory.resolve("Provider.notable.graphqls").apply {
                writeText(
                    """
                    type ProviderRecord { id: ID! }
                    extend type Query { providerRecord: ProviderRecord }
                    """.trimIndent()
                )
            }

            val error = shouldThrow<IllegalArgumentException> {
                discoverPersistentTypeNames(
                    listOf(notable),
                    ViaductSchemaFactory.fromTypeDefinitionRegistry("type Query { ping: String }"),
                )
            }
            error.message shouldContain "${notable.path}:2:1"
            error.message shouldContain "extensions are not allowed"
        } finally {
            schemaDirectory.deleteRecursively()
        }
    }

    test("rejects ordinary files that extend notable-defined types") {
        val schemaDirectory = Files.createTempDirectory("notable-cross-boundary").toFile()
        try {
            val notable = schemaDirectory.resolve("Provider.notable.graphqls").apply {
                writeText("type ProviderRecord { id: ID! }")
            }
            val ordinary = schemaDirectory.resolve("ProviderExtension.graphqls").apply {
                writeText("extend type ProviderRecord { displayName: String }")
            }

            val error = shouldThrow<IllegalArgumentException> {
                discoverPersistentTypeNames(
                    listOf(notable, ordinary),
                    ViaductSchemaFactory.fromTypeDefinitionRegistry("type Query { ping: String }"),
                )
            }
            error.message shouldContain "${ordinary.path}:1:1"
            error.message shouldContain "defined in notable file ${notable.path}"
        } finally {
            schemaDirectory.deleteRecursively()
        }
    }

    test("generates every local model and its GraphQL-authored relationships") {
        val centralSchemaDirectory = java.io.File("build/viaduct/centralSchema")
        val schemaFiles = centralSchemaDirectory.walkTopDown()
            .filter { it.isFile && it.extension == "graphqls" }
            .sortedBy { it.relativeTo(centralSchemaDirectory).path }
            .toList()
        val productionSchema = ViaductSchemaFactory.fromTypeDefinitionRegistry(schemaFiles)
        val persistentTypes = discoverPersistentTypeNames(schemaFiles, productionSchema)
        persistentTypes shouldBe setOf(
            "AccessRequest",
            "DiscordServerRoleGroup",
            "ExternalGroup",
            "ExternalGroupAccess",
            "ExternalIdentity",
            "Group",
            "GroupMember",
            "ImportRequest",
            "OnboardingRequest",
            "Person",
            "SyncJob",
            "TenantAsset",
            "TenantAssetPolicy",
        )

        persistentTypes.forEach { typeName ->
            val type = productionSchema.types.getValue(typeName) as ViaductSchema.Object
            SchemaAnalysis.isNode(type) shouldBe true
            type.appliedDirectives.any { it.name == "db" } shouldBe true
            SchemaAnalysis.isSelectiveResolver(type) shouldBe true
        }

        val productionModel = PersistenceModelBuilder()
            .build(productionSchema, persistentTypes)
        val relationships = productionModel.entities.flatMap { entity ->
            entity.attributes.filter {
                it is PersistenceToOneAttribute || it is PersistenceToManyAttribute
            }.map { "${entity.graphqlName}.${it.name}" }
        }.toSet()
        relationships shouldBe setOf(
            "AccessRequest.externalGroup",
            "AccessRequest.group",
            "DiscordServerRoleGroup.externalGroup",
            "DiscordServerRoleGroup.server",
            "ExternalGroupAccess.externalGroup",
            "ExternalGroupAccess.group",
            "ExternalIdentity.person",
            "Group.externalAccesses",
            "Group.members",
            "GroupMember.person",
            "ImportRequest.resultGroup",
            "OnboardingRequest.person",
            "SyncJob.externalGroup",
            "TenantAsset.policies",
            "TenantAssetPolicy.group",
            "TenantAssetPolicy.tenantAsset",
        )
        val resolverBackedConnections = setOf(
            "Group.members",
            "Group.externalAccesses",
        )
        relationships.forEach { coordinate ->
            val (typeName, fieldName) = coordinate.split(".")
            val type = productionSchema.types.getValue(typeName) as ViaductSchema.Object
            type.field(fieldName)!!.appliedDirectives.any { it.name == "resolver" } shouldBe
                (coordinate in resolverBackedConnections)
        }
    }

    test("loads consumer naming strategies and metadata customizers after compilation") {
        val overlay = java.io.File(
            "build/generated/schema-generation-test-customized-model/" +
                "META-INF/pg-graphql-overlay.sql"
        ).readText()

        overlay shouldContain "COMMENT ON TABLE \"public\".\"custom_groups\""
        overlay shouldContain "custom_group_members"
    }

    test("Liquibase uses the exact shared Hibernate metadata bootstrap") {
        val configuration = customizedMetadataConfiguration()
        val directTables = HibernateMetadataBootstrap.build(configuration).use {
            metadataTableNames(it.metadata)
        }

        val resourceAccessor = ClassLoaderResourceAccessor(javaClass.classLoader)
        ViaductHibernateDatabase.reference(configuration).use { reference ->
            val database = DatabaseFactory.getInstance().openDatabase(
                reference.url,
                null,
                null,
                null,
                resourceAccessor,
            )
            try {
                database.shortName shouldBe "hibernateViaduct"
                metadataTableNames((database as HibernateDatabase).metadata) shouldBe directTables
            } finally {
                database.close()
                resourceAccessor.close()
            }
        }
    }

    test("Liquibase sees a complete replacement mapping through the shared bootstrap") {
        val generatedMapping = java.io.File(
            "build/generated/schema-generation-test-model/resources/META-INF/orm.xml"
        )
        val replacementDirectory =
            Files.createTempDirectory("viaduct-liquibase-replacement").toFile()
        try {
            val replacementMapping = replacementDirectory.resolve("orm.xml")
            val replacementXml = generatedMapping.readText().replace(
                """<table name="Group"/>""",
                """<table name="replacement_group"/>""",
            )
            replacementXml shouldContain """<table name="replacement_group"/>"""
            replacementMapping.writeText(replacementXml)

            val replacementConfiguration = metadataConfigurationFor(
                mappingFile = replacementMapping,
                physicalNamingStrategyClassName = ViaductPhysicalNamingStrategy::class.java.name,
            )
            val directTables = HibernateMetadataBootstrap
                .build(replacementConfiguration)
                .use { metadataTableNames(it.metadata) }
            directTables.contains("replacement_groups") shouldBe true

            val resourceAccessor = ClassLoaderResourceAccessor(javaClass.classLoader)
            ViaductHibernateDatabase.reference(replacementConfiguration).use { reference ->
                val database = DatabaseFactory.getInstance().openDatabase(
                    reference.url,
                    null,
                    null,
                    null,
                    resourceAccessor,
                )
                try {
                    metadataTableNames((database as HibernateDatabase).metadata) shouldBe directTables
                } finally {
                    database.close()
                    resourceAccessor.close()
                }
            }
        } finally {
            replacementDirectory.deleteRecursively()
        }
    }

    test("rejects ambiguous inverse relationships") {
        val ambiguousSchema = ViaductSchemaFactory.fromTypeDefinitionRegistry(
            """
            type Source {
              id: ID!
              targets: [Target!]!
            }

            type Target {
              id: ID!
              owner: Source!
              reviewer: Source!
            }
            """.trimIndent()
        )

        val error = shouldThrow<IllegalArgumentException> {
            PersistenceModelBuilder().build(
                ambiguousSchema,
                setOf("Source", "Target"),
            )
        }
        error.message shouldContain "multiple references back"
    }

    test("rejects scalar IDs that shadow GraphQL object relationships") {
        val shadowedSchema = ViaductSchemaFactory.fromTypeDefinitionRegistry(
            """
            type Group {
              id: ID!
            }

            type Membership {
              id: ID!
              group: Group!
              groupId: ID!
            }
            """.trimIndent()
        )

        val error = shouldThrow<IllegalArgumentException> {
            PersistenceModelBuilder().build(
                shadowedSchema,
                setOf("Group", "Membership"),
            )
        }
        error.message shouldContain "group/groupId"
    }

    test("rejects resolver-owned fields reachable from a pg_graphql db") {
        val invalidSchema = ViaductSchemaFactory.fromTypeDefinitionRegistry(
            """
            directive @resolver on FIELD_DEFINITION
            directive @db on OBJECT

            type Query {
              widget: Widget
            }

            type Widget @db {
              child: WidgetChild!
            }

            type WidgetChild {
              computed: String! @resolver
            }
            """.trimIndent()
        )

        val error = shouldThrow<IllegalStateException> {
            validatePgGraphqlDbs(invalidSchema)
        }
        error.message shouldContain "Widget.child.computed"
    }
})

private fun customizedMetadataConfiguration(): HibernateMetadataConfiguration =
    metadataConfigurationFor(
        mappingFile =
            File(
                "build/generated/schema-generation-test-model/resources/META-INF/orm.xml",
            ),
        physicalNamingStrategyClassName = PrefixedPhysicalNamingStrategy::class.java.name,
        metadataCustomizerClassNames = listOf(NoOpHibernateMetadataCustomizer::class.java.name),
    )

private fun metadataConfigurationFor(
    mappingFile: File,
    physicalNamingStrategyClassName: String = ViaductPhysicalNamingStrategy::class.java.name,
    metadataCustomizerClassNames: List<String> = emptyList(),
): HibernateMetadataConfiguration {
    val classpath =
        (
            System.getProperty("java.class.path")
                .split(File.pathSeparator)
                .map(::File) +
                listOf(
                    File("build/classes/kotlin/main"),
                    File("build/classes/kotlin/test"),
                )
        ).filter(File::exists).distinct()
    return HibernateMetadataConfiguration(
        mappingFile = mappingFile,
        classpath = classpath,
        managedClassNames = Regex("""class="([^"]+)"""").findAll(mappingFile.readText()).map { it.groupValues[1] }.toList(),
        implicitNamingStrategyClassName = ViaductImplicitNamingStrategy::class.java.name,
        physicalNamingStrategyClassName = physicalNamingStrategyClassName,
        metadataCustomizerClassNames = metadataCustomizerClassNames,
        dialectClassName = HibernateMetadataConfiguration.DEFAULT_DIALECT,
        hibernateSettings = HibernateMetadataConfiguration.defaultSettings(),
    )
}

private fun metadataTableNames(metadata: Metadata): Set<String> =
    metadata.collectTableMappings()
        .filter { it.isPhysicalTable }
        .map { it.name }
        .toSet()

class PrefixedPhysicalNamingStrategy : ViaductPhysicalNamingStrategy() {
    override fun toPhysicalTableName(
        logicalName: Identifier,
        jdbcEnvironment: JdbcEnvironment,
    ): Identifier {
        val defaultName = super.toPhysicalTableName(logicalName, jdbcEnvironment)
        return Identifier.toIdentifier("custom_${defaultName.text}", defaultName.isQuoted)
    }
}

class NoOpHibernateMetadataCustomizer : HibernateMetadataCustomizer {
    override fun customize(metadataBuilder: MetadataBuilder) = Unit
}
