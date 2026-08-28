package com.example

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import dev.viaduct.persistence.pggraphql.translation.PgGraphqlFieldCoordinate
import dev.viaduct.persistence.pggraphql.translation.PgGraphqlTranslation
import dev.viaduct.persistence.pggraphql.translation.PgGraphqlTranslationSchema
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import jakarta.persistence.EntityManagerFactory
import jakarta.persistence.Persistence
import java.sql.Connection
import java.sql.DriverManager
import java.util.UUID
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class SchemaGenerationIntegrationTest : FunSpec({
    val adminJdbcUrl = System.getenv("SCHEMA_TEST_DATABASE_URL")
        ?: "jdbc:postgresql://127.0.0.1:54322/postgres"
    val databaseUser = System.getenv("SCHEMA_TEST_DATABASE_USER") ?: "postgres"
    val databasePassword = System.getenv("SCHEMA_TEST_DATABASE_PASSWORD") ?: "postgres"
    val databaseName = "gateloom_schema_${UUID.randomUUID().toString().replace("-", "")}"
    val scratchJdbcUrl = adminJdbcUrl.withSchemaTestDatabase(databaseName)
    val objectMapper = jacksonObjectMapper()
    var entityManagerFactory: EntityManagerFactory? = null

    beforeSpec {
        require(
            adminJdbcUrl.startsWith("jdbc:postgresql://127.0.0.1:") ||
                adminJdbcUrl.startsWith("jdbc:postgresql://localhost:")
        ) {
            "Schema generation tests only run against local PostgreSQL"
        }
        DriverManager.getConnection(adminJdbcUrl, databaseUser, databasePassword).use {
            it.createStatement().execute("""CREATE DATABASE "$databaseName"""")
        }
        DriverManager.getConnection(scratchJdbcUrl, databaseUser, databasePassword).use {
            it.bootstrapSchemaGenerationDatabase()
        }

        entityManagerFactory = Persistence.createEntityManagerFactory(
            "gateloom-schema",
            mapOf(
                "jakarta.persistence.jdbc.url" to scratchJdbcUrl,
                "jakarta.persistence.jdbc.user" to databaseUser,
                "jakarta.persistence.jdbc.password" to databasePassword,
                "jakarta.persistence.jdbc.driver" to "org.postgresql.Driver",
            ),
        ).also { factory ->
            factory.schemaManager.create(false)
        }

        DriverManager.getConnection(scratchJdbcUrl, databaseUser, databasePassword).use {
            val metadata = checkNotNull(
                SchemaGenerationIntegrationTest::class.java.classLoader
                    .getResource("META-INF/pg-graphql.sql")
            ).readText()
            it.createStatement().use { statement ->
                statement.execute(metadata)
                statement.execute(metadata)
            }
            it.seedGeneratedSchema()
        }
    }

    afterSpec {
        entityManagerFactory?.close()
        DriverManager.getConnection(adminJdbcUrl, databaseUser, databasePassword).use {
            it.prepareStatement(
                """
                SELECT pg_terminate_backend(pid)
                FROM pg_stat_activity
                WHERE datname = ? AND pid <> pg_backend_pid()
                """.trimIndent()
            ).use { statement ->
                statement.setString(1, databaseName)
                statement.execute()
            }
            it.createStatement().execute("""DROP DATABASE IF EXISTS "$databaseName"""")
        }
    }

    test("generates and queries every local GraphQL model and relationship") {
        val responseText = DriverManager.getConnection(
            scratchJdbcUrl,
            databaseUser,
            databasePassword,
        ).use { connection ->
            connection.createStatement().use { statement ->
                statement.executeQuery(
                    """
                    SELECT graphql.resolve(
                      ${'$'}graphql${'$'}
                      {
                        accessRequestCollection {
                          edges { node { id externalGroup { id } group { id } } }
                        }
                        externalGroupCollection { edges { node { id name } } }
                        externalGroupAccessCollection {
                          edges { node { id externalGroup { id } group { id } } }
                        }
                        externalIdentityCollection {
                          edges { node { id person { id } } }
                        }
                        groupCollection {
                          edges {
                            node {
                              id
                              members { edges { node { id person { id } } } }
                              externalAccesses { edges { node { id } } }
                            }
                          }
                        }
                        groupMemberCollection { edges { node { id person { id } } } }
                        importRequestCollection {
                          edges { node { id resultGroup { id } } }
                        }
                        onboardingRequestCollection {
                          edges { node { id person { id } } }
                        }
                        personCollection { edges { node { id displayName } } }
                        syncJobCollection {
                          edges { node { id externalGroup { id } } }
                        }
                        tenantAssetCollection {
                          edges { node { id policies { edges { node { id } } } } }
                        }
                        tenantAssetPolicyCollection {
                          edges { node { id tenantAsset { id } group { id } } }
                        }
                      }
                      ${'$'}graphql${'$'}
                    )::text
                    """.trimIndent()
                ).use { result ->
                    result.next() shouldBe true
                    result.getString(1)
                }
            }
        }

        val response = objectMapper.readTree(responseText)
        response["errors"]?.toString() shouldBe null
        val collectionFields = listOf(
            "accessRequestCollection",
            "externalGroupCollection",
            "externalGroupAccessCollection",
            "externalIdentityCollection",
            "groupCollection",
            "groupMemberCollection",
            "importRequestCollection",
            "onboardingRequestCollection",
            "personCollection",
            "syncJobCollection",
            "tenantAssetCollection",
            "tenantAssetPolicyCollection",
        )
        collectionFields.forEach { field ->
            response["data"][field]["edges"].size() shouldBe 1
        }
    }

    test("generated overlay is repeatable without an encode helper function") {
        DriverManager.getConnection(
            scratchJdbcUrl,
            databaseUser,
            databasePassword,
        ).use { connection ->
            connection.createStatement().executeQuery(
                """
                SELECT to_regprocedure('public.encode_global_id(text,text)')
                """.trimIndent()
            ).use { result ->
                result.next() shouldBe true
                result.getString(1) shouldBe null
            }
        }
    }

    test("translates a Viaduct subtree through pg graphql and restores its response shape") {
        val translatedFragment = PgGraphqlTranslation.translateSelectionDocument(
            """
            fragment Main on GroupCollection {
              nodes {
                id
                name
                members {
                  nodes {
                    person { id displayName }
                  }
                }
              }
            }
            """.trimIndent(),
            generatedTranslationSchema(),
        )
        val query = PgGraphqlTranslation.buildRootQuery(
            field = "groupCollection",
            arguments = "",
            variableDefinitions = "",
            fragmentDocument = translatedFragment,
            singleViaFilteredCollection = false,
        )
        val responseText = DriverManager.getConnection(
            scratchJdbcUrl,
            databaseUser,
            databasePassword,
        ).use { connection ->
            connection.prepareStatement("SELECT graphql.resolve(?)::text").use { statement ->
                statement.setString(1, query)
                statement.executeQuery().use { result ->
                    result.next() shouldBe true
                    result.getString(1)
                }
            }
        }

        val envelope = Json.parseToJsonElement(responseText).jsonObject
        envelope["errors"] shouldBe null
        val pgGraphqlCollection = envelope["data"]!!.jsonObject["groupCollection"]!!
        val restored = PgGraphqlTranslation
            .restoreViaductResponseShape(pgGraphqlCollection)
            .jsonObject
        val group = restored["nodes"]!!.jsonArray.single().jsonObject
        group["name"]!!.jsonPrimitive.content shouldBe "Generated group"
        val membership = group["members"]!!
            .jsonObject["nodes"]!!
            .jsonArray
            .single()
            .jsonObject
        membership["person"]!!
            .jsonObject["displayName"]!!
            .jsonPrimitive.content shouldBe "Generated person"
    }
})

private fun Connection.bootstrapSchemaGenerationDatabase() {
    createStatement().use { statement ->
        statement.execute("CREATE EXTENSION IF NOT EXISTS pgcrypto")
        statement.execute("CREATE EXTENSION IF NOT EXISTS pg_graphql")
    }
}

private fun generatedTranslationSchema(): PgGraphqlTranslationSchema = PgGraphqlTranslationSchema(
    collectionElementTypes = mapOf(
        "GroupCollection" to "Group",
        "GroupMemberCollection" to "GroupMember",
    ),
    fieldTypes = mapOf(
        PgGraphqlFieldCoordinate("Group", "members") to "GroupMemberCollection",
        PgGraphqlFieldCoordinate("GroupMember", "person") to "Person",
    ),
)

private fun Connection.seedGeneratedSchema() {
    val personId = "10000000-0000-0000-0000-000000000001"
    val groupId = "20000000-0000-0000-0000-000000000001"
    val externalGroupId = "30000000-0000-0000-0000-000000000001"
    createStatement().use { statement ->
        statement.execute(
            """
            INSERT INTO public.persons (_uuid_id, display_name, created_at)
            VALUES ('$personId', 'Generated person', now());

            INSERT INTO public.groups
              (_uuid_id, name, created_by, status, created_at, updated_at)
            VALUES
              ('$groupId', 'Generated group',
               '00000000-0000-0000-0000-000000000001', 'ACTIVE', now(), now());

            INSERT INTO public.external_groups
              (_uuid_id, group_type, tenant_name, external_id, name, requestable, created_at)
            VALUES
              ('$externalGroupId', 'GITHUB_TEAM', 'github', 'team-1',
               'Generated external group', true, now());

            INSERT INTO public.group_members (_uuid_id, group_id, person_id, joined_at)
            VALUES
              ('40000000-0000-0000-0000-000000000001', '$groupId', '$personId', now());

            INSERT INTO public.external_group_accesses
              (_uuid_id, policy_type, group_id, external_group_id,
               permission, sync_status, created_at)
            VALUES
              ('50000000-0000-0000-0000-000000000001', 'GITHUB_TEAM',
               '$groupId', '$externalGroupId', 'MEMBER', 'HEALTHY', now());

            INSERT INTO public.external_identities
              (_uuid_id, person_id, provider, external_user_id,
               external_username, created_at)
            VALUES
              ('60000000-0000-0000-0000-000000000001', '$personId',
               'github', 'provider-1', 'generated-user', now());

            INSERT INTO public.sync_jobs
              (_uuid_id, external_group_id, group_type, tenant_name, action,
               status, attempt_count, created_at)
            VALUES
              ('70000000-0000-0000-0000-000000000001', '$externalGroupId',
               'GITHUB_TEAM', 'github', 'PREVIEW_ASSET', 'PENDING', 0, now());

            INSERT INTO public.tenant_assets (_uuid_id, tenant_name, created_at)
            VALUES ('80000000-0000-0000-0000-000000000001', 'default', now());

            INSERT INTO public.tenant_asset_policies
              (_uuid_id, tenant_asset_id, group_id, permission, created_at)
            VALUES
              ('90000000-0000-0000-0000-000000000001',
               '80000000-0000-0000-0000-000000000001',
               '$groupId', 'EDITOR', now());

            INSERT INTO public.access_requests
              (_uuid_id, tenant_name, external_group_id, group_id, requested_permission,
               status, requested_by, requested_at)
            VALUES
              ('a0000000-0000-0000-0000-000000000001', 'github',
               '$externalGroupId', '$groupId', 'MEMBER', 'PENDING',
               '00000000-0000-0000-0000-000000000001', now());

            INSERT INTO public.import_requests
              (_uuid_id, tenant_name, team_slug, team_name, org, group_name, status,
               requested_by, requested_at, result_group_id)
            VALUES
              ('b0000000-0000-0000-0000-000000000001', 'github', 'team',
               'Generated team', 'org', 'Imported group', 'APPROVED',
               '00000000-0000-0000-0000-000000000001', now(), '$groupId');

            INSERT INTO public.onboarding_requests
              (_uuid_id, person_id, status, created_at, requires_approval)
            VALUES
              ('c0000000-0000-0000-0000-000000000001', '$personId',
               'PENDING', now(), true);
            """.trimIndent()
        )
    }
}

private fun String.withSchemaTestDatabase(databaseName: String): String {
    val queryIndex = indexOf('?')
    val base = if (queryIndex >= 0) substring(0, queryIndex) else this
    val query = if (queryIndex >= 0) substring(queryIndex) else ""
    return "${base.substringBeforeLast('/')}/$databaseName$query"
}
