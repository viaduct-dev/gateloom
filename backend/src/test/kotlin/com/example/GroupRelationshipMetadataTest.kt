package com.example

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files
import java.nio.file.Path
import java.sql.DriverManager
import java.util.UUID

/** Exercises the actual pg_graphql catalog and nested Dashboard projection. */
class GroupRelationshipMetadataTest : FunSpec({
    test("metadata repair restores nested group members and external access after FK recreation") {
        val url = System.getenv("SCHEMA_TEST_DATABASE_URL") ?: "jdbc:postgresql://127.0.0.1:54322/postgres"
        require(url.startsWith("jdbc:postgresql://127.0.0.1:") || url.startsWith("jdbc:postgresql://localhost:"))
        DriverManager.getConnection(url,
            System.getenv("SCHEMA_TEST_DATABASE_USER") ?: "postgres",
            System.getenv("SCHEMA_TEST_DATABASE_PASSWORD") ?: "postgres",
        ).use { db ->
            db.autoCommit = false
            db.createStatement().use { it.execute("SET LOCAL search_path = core, discord, google, github, asana, buffer, public, extensions") }
            try {
                val group = UUID.randomUUID().toString()
                val creator = UUID.randomUUID().toString()
                val asset = UUID.randomUUID().toString()
                db.createStatement().use { statement ->
                    statement.execute("INSERT INTO auth.users(id,email,aud,role,raw_user_meta_data,raw_app_meta_data) VALUES ('$creator','metadata-$creator@example.com','authenticated','authenticated','{}','{}')")
                    statement.execute("UPDATE persons SET display_name='Metadata Test' WHERE auth_user_id='$creator'")
                    statement.execute("INSERT INTO groups(_uuid_id,name,created_by) VALUES ('$group','GraphQL metadata regression','$creator')")
                    statement.execute("INSERT INTO group_members(group_id,person_id) SELECT '$group',_uuid_id FROM persons WHERE auth_user_id='$creator' ON CONFLICT DO NOTHING")
                    statement.execute("INSERT INTO external_groups(_uuid_id,group_type,tenant_name,external_id,name) VALUES ('$asset','GOOGLE_GROUP','google','metadata-$asset','Metadata Docs')")
                    statement.execute("INSERT INTO external_group_accesses(policy_type,group_id,external_group_id,permission,sync_status) VALUES ('GOOGLE_GROUP','$group','$asset','MEMBER','HEALTHY')")
                    for ((table, constraint) in listOf(
                        "external_group_accesses" to "external_group_accesses_group_id_fkey",
                        "access_requests" to "access_requests_group_id_fkey",
                        "tenant_asset_policies" to "tenant_asset_policies_group_id_fkey",
                    )) statement.execute("COMMENT ON CONSTRAINT $constraint ON core.$table IS NULL")
                }
                val query = """
                    {
                      groupCollection(filter: {uuidId: {eq: "$group"}}) {
                        edges { node {
                          id name
                          members(first: 1) {
                            edges { node { id person { id displayName } } }
                            pageInfo { hasNextPage endCursor }
                          }
                          externalAccesses(first: 1) {
                            edges { node { id group { id } externalGroup { id name groupType } syncStatus } }
                            pageInfo { hasNextPage endCursor }
                          }
                        } }
                      }
                      accessRequestCollection(first: 1) { edges { node { group { id } } } }
                      tenantAssetPolicyCollection(first: 1) { edges { node { group { id } } } }
                    }
                """.trimIndent()
                fun fetch() = db.prepareStatement("SELECT graphql.resolve(?::text)::text").use { statement ->
                    statement.setString(1, query)
                    statement.executeQuery().use { rows ->
                        check(rows.next())
                        jacksonObjectMapper().readTree(rows.getString(1))
                    }
                }
                fetch().path("errors").toString() shouldContain "Unknown field 'externalAccesses'"
                db.createStatement().use { statement ->
                    statement.execute(Files.readString(Path.of("../schema/migrations/core/V20261013000000__restore_group_relationship_graphql_names.sql")).replace("public.", "core."))
                }
                val response = fetch()
                response["errors"] shouldBe null
                val node = response.path("data").path("groupCollection").path("edges")[0].path("node")
                node.path("members").path("edges")[0].path("node").path("person").path("displayName").asText() shouldBe "Metadata Test"
                val access = node.path("externalAccesses").path("edges")[0].path("node")
                access.path("syncStatus").asText() shouldBe "HEALTHY"
                access.path("externalGroup").path("name").asText() shouldBe "Metadata Docs"
                access.path("externalGroup").path("groupType").asText() shouldBe "GOOGLE_GROUP"
                access.path("group").path("id").asText() shouldBe node.path("id").asText()
            } finally {
                // Fixture rows and intentionally broken metadata never leave this transaction.
                db.rollback()
            }
        }
    }
})
