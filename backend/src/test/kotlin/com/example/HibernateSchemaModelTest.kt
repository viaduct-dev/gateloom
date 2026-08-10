package com.example

import com.example.schema.HibernateSchemaModelBuilder
import com.example.schema.HibernateSchemaModelWriter
import com.example.schema.HibernateToManyAttribute
import com.example.schema.HibernateToOneAttribute
import com.example.schema.discoverPersistentTypeNames
import com.example.schema.validatePgGraphqlSubtrees
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files
import javax.xml.parsers.DocumentBuilderFactory
import viaduct.graphql.schema.graphqljava.extensions.ViaductSchemaFactory

class HibernateSchemaModelTest : FunSpec({
    val schema = ViaductSchemaFactory.fromTypeDefinitionRegistry(
        """
        directive @resolver on FIELD_DEFINITION
        directive @subtree on OBJECT

        interface Node {
          id: ID!
        }

        type Query {
          group: Group
        }

        type Group implements Node @subtree {
          id: ID!
          name: String!
          members: GroupMemberCollection!
          computed: String! @resolver
        }

        type GroupMemberCollection @subtree {
          nodes: [GroupMember!]!
        }

        type GroupMember @subtree {
          id: ID!
          person: Person! @resolver
        }

        type Person implements Node @subtree {
          id: ID!
          displayName: String
        }
        """.trimIndent()
    )

    val model = HibernateSchemaModelBuilder("com.example.schema.model").build(
        schema,
        setOf("Group", "GroupMember", "Person"),
    )

    test("uses Viaduct object relationships and excludes resolver-owned fields") {
        val group = model.entities.single { it.graphqlName == "Group" }
        group.attributes.map { it.name } shouldContainExactly
            listOf("internalId", "id", "name", "members")

        group.attributes.single { it.name == "members" } shouldBe
            HibernateToManyAttribute(
                name = "members",
                nullable = false,
                targetClassName = "GroupMemberEntity",
                joinColumnName = "group_id",
                mappedBy = null,
            )

        val membership = model.entities.single { it.graphqlName == "GroupMember" }
        membership.attributes.single { it.name == "person" } shouldBe
            HibernateToOneAttribute(
                name = "person",
                nullable = false,
                targetClassName = "PersonEntity",
                joinColumnName = "person_id",
            )
    }

    test("renders plain entity classes without persistence annotations") {
        val group = model.entities.single { it.graphqlName == "Group" }
        val source = HibernateSchemaModelWriter().renderEntity(model, group)

        source.contains("@Entity") shouldBe false
        source.contains("@OneToMany") shouldBe false
        source.contains("open class GroupEntity") shouldBe true
        source.contains("MutableList<GroupMemberEntity>") shouldBe true
    }

    test("writes directed relationships to standard JPA XML") {
        val outputDirectory = Files.createTempDirectory("hibernate-schema-model").toFile()
        try {
            HibernateSchemaModelWriter().write(model, outputDirectory)
            val mappingFile = outputDirectory.resolve("resources/META-INF/orm.xml")
            val document = DocumentBuilderFactory.newInstance()
                .newDocumentBuilder()
                .parse(mappingFile)

            val joinColumns = document.getElementsByTagName("join-column")
            (0 until joinColumns.length)
                .map { joinColumns.item(it).attributes.getNamedItem("name").nodeValue }
                .toSet() shouldBe setOf("group_id", "person_id")
            mappingFile.readText() shouldContain "column-definition=\"text\""
            outputDirectory.resolve("resources/META-INF/pg-graphql.sql").readText() shouldContain
                "GENERATED ALWAYS AS (public.encode_global_id('Group', _uuid_id::text))"
        } finally {
            outputDirectory.deleteRecursively()
        }
    }

    test("discovers persistent types and excludes notable files") {
        val schemaDirectory = Files.createTempDirectory("persistent-type-discovery").toFile()
        try {
            val persistent = schemaDirectory.resolve("Local.graphqls").apply {
                writeText("type LocalRecord { id: ID!, name: String! }")
            }
            val external = schemaDirectory.resolve("Provider.notable.graphqls").apply {
                writeText("type ProviderRecord { id: ID!, name: String! }")
            }

            discoverPersistentTypeNames(listOf(persistent, external)) shouldBe setOf("LocalRecord")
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
        val persistentTypes = discoverPersistentTypeNames(schemaFiles)
        persistentTypes shouldBe setOf(
            "AccessRequest",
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

        val productionSchema = ViaductSchemaFactory.fromTypeDefinitionRegistry(schemaFiles)
        val productionModel = HibernateSchemaModelBuilder("com.example.schema.model")
            .build(productionSchema, persistentTypes)
        val relationships = productionModel.entities.flatMap { entity ->
            entity.attributes.filter {
                it is HibernateToOneAttribute || it is HibernateToManyAttribute
            }.map { "${entity.graphqlName}.${it.name}" }
        }.toSet()
        relationships shouldBe setOf(
            "AccessRequest.externalGroup",
            "AccessRequest.group",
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
            HibernateSchemaModelBuilder("com.example.schema.model").build(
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
            HibernateSchemaModelBuilder("com.example.schema.model").build(
                shadowedSchema,
                setOf("Group", "Membership"),
            )
        }
        error.message shouldContain "group/groupId"
    }

    test("rejects resolver-owned fields reachable from a pg_graphql subtree") {
        val invalidSchema = ViaductSchemaFactory.fromTypeDefinitionRegistry(
            """
            directive @resolver on FIELD_DEFINITION
            directive @subtree on OBJECT

            type Query {
              widget: Widget
            }

            type Widget @subtree {
              child: WidgetChild!
            }

            type WidgetChild {
              computed: String! @resolver
            }
            """.trimIndent()
        )

        val error = shouldThrow<IllegalStateException> {
            validatePgGraphqlSubtrees(invalidSchema)
        }
        error.message shouldContain "Widget.child.computed"
    }
})
