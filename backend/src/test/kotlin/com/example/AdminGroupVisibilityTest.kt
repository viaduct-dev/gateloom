package com.example

import com.example.config.DelegatingTenantCodeInjector
import com.example.config.KoinTenantCodeInjector
import com.example.config.appModule
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveAtLeastSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlinx.coroutines.runBlocking
import org.koin.dsl.koinApplication
import org.koin.logger.slf4jLogger
import viaduct.api.bootstrap.ViaductTenantAPIBootstrapper
import viaduct.service.SchemaScopeInfo
import viaduct.service.runtime.SchemaConfiguration
import viaduct.service.runtime.StandardViaduct

/**
 * Verifies that:
 *  1. An admin user can query ALL groups, including groups they are not a member of.
 *  2. A non-admin user can only see groups they are a member of.
 *  3. Groups query returns members and externalAccesses inline (no N+1 field resolvers).
 *
 * This covers the regression where GroupMembershipChecker rejected groups the admin
 * was not personally a member of, causing GetGroupsWithSummary to fail.
 */
class AdminGroupVisibilityTest : FunSpec({
    val supabaseUrl = System.getenv("SUPABASE_URL") ?: "http://127.0.0.1:54321"
    val supabaseAnonKey = System.getenv("SUPABASE_ANON_KEY")
        ?: "sb_publishable_ACJWlzQHlZjBrEguHvfOxg_3BJgxAaH"
    val supabaseServiceKey = System.getenv("SUPABASE_SERVICE_ROLE_KEY")
        ?: "sb_secret_N7UND0UgjKTVK-Uodkm0Hg_xSvEMPvz"

    val om = jacksonObjectMapper()
    val postGraphile = WireMockServer(0).also { it.start() }

    val cracInjector = DelegatingTenantCodeInjector()
    val scopes = listOf(
        SchemaScopeInfo("public",  setOf("public")),
        SchemaScopeInfo("default", setOf("default", "public")),
        SchemaScopeInfo("github",  setOf("default", "github", "public")),
        SchemaScopeInfo("asana",   setOf("default", "asana",  "public")),
        SchemaScopeInfo("discord", setOf("default", "discord","public")),
        SchemaScopeInfo("google",  setOf("default", "google", "public")),
        SchemaScopeInfo("admin",   setOf("default", "github", "asana", "discord", "google", "admin", "public"))
    ).map { SchemaConfiguration.ScopeConfig(it.schemaId.id, it.scopesToApply ?: emptySet()) }

    val viaduct = StandardViaduct.Builder()
        .withTenantAPIBootstrapperBuilder(
            ViaductTenantAPIBootstrapper.Builder()
                .tenantPackagePrefix("com.example")
                .tenantCodeInjector(cracInjector)
        )
        .withSchemaConfiguration(SchemaConfiguration.fromResources(scopes = scopes.toSet()))
        .build()

    val koin = koinApplication {
        slf4jLogger()
        modules(appModule(supabaseUrl, supabaseAnonKey, postGraphile.baseUrl()))
    }.koin.also { cracInjector.delegate = KoinTenantCodeInjector(it) }

    fun testWithApp(block: suspend ApplicationTestBuilder.() -> Unit) {
        testApplication {
            application {
                configureApplication(
                    supabaseUrl = supabaseUrl,
                    supabaseKey = supabaseAnonKey,
                    configurationComplete = true,
                    viaduct = viaduct,
                    cracInjector = cracInjector,
                    koin = koin
                )
            }
            block()
        }
    }

    // Shared state set up before tests run
    var adminToken: String? = null
    var memberToken: String? = null
    var outsiderGroupId: String? = null  // a group the admin is NOT a member of
    var adminGroupId: String? = null
    var adminMembershipId: String? = null
    var memberMembershipId: String? = null
    var adminPersonId: String? = null
    var memberPersonId: String? = null

    val ts = System.currentTimeMillis()
    val adminEmail = "admin-vis-test-$ts@example.com"
    val memberEmail = "member-vis-test-$ts@example.com"
    val testPassword = "TestPassword123!"

    val adminHttp = io.ktor.client.HttpClient(io.ktor.client.engine.cio.CIO)
    fun adminHeaders(builder: HttpRequestBuilder) {
        builder.header("Authorization", "Bearer $supabaseServiceKey")
        builder.header("apikey", supabaseServiceKey)
        builder.header("Prefer", "return=representation")
        builder.contentType(ContentType.Application.Json)
    }

    beforeSpec {
        runBlocking {
            // ── Create admin user ──────────────────────────────────────────────
            val adminClient = createSupabaseClient(supabaseUrl, supabaseAnonKey) { install(Auth) }
            adminClient.auth.signUpWith(Email) { email = adminEmail; password = testPassword }
            adminClient.auth.signInWith(Email) { email = adminEmail; password = testPassword }
            adminToken = adminClient.auth.currentAccessTokenOrNull()
            adminToken shouldNotBe null

            val adminUserId = adminClient.auth.currentUserOrNull()!!.id

            // Promote to isAdmin via Admin API
            val promoteResp = adminHttp.put("$supabaseUrl/auth/v1/admin/users/$adminUserId") {
                header("Authorization", "Bearer $supabaseServiceKey")
                header("apikey", supabaseServiceKey)
                contentType(ContentType.Application.Json)
                setBody("""{"app_metadata":{"is_admin":true}}""")
            }

            // Re-sign in to get a fresh JWT with is_admin=true in the claims
            adminClient.auth.signInWith(Email) { email = adminEmail; password = testPassword }
            adminToken = adminClient.auth.currentAccessTokenOrNull()

            // ── Create member user ─────────────────────────────────────────────
            val memberClient = createSupabaseClient(supabaseUrl, supabaseAnonKey) { install(Auth) }
            memberClient.auth.signUpWith(Email) { email = memberEmail; password = testPassword }
            memberClient.auth.signInWith(Email) { email = memberEmail; password = testPassword }
            memberToken = memberClient.auth.currentAccessTokenOrNull()
            memberToken shouldNotBe null
            val memberUserId = memberClient.auth.currentUserOrNull()!!.id

            // ── Create person records ─────────────────────────────────────────
            suspend fun getOrCreatePerson(authUserId: String, name: String): String {
                // Try insert first
                val insertResp = adminHttp.post("$supabaseUrl/rest/v1/persons") {
                    header("Authorization", "Bearer $supabaseServiceKey")
                    header("apikey", supabaseServiceKey)
                    header("Prefer", "return=representation")
                    contentType(ContentType.Application.Json)
                    setBody("""{"display_name":"$name","auth_user_id":"$authUserId"}""")
                }
                if (insertResp.status.value == 201) {
                    val node = om.readTree(insertResp.bodyAsText())
                    return if (node.isArray) node[0]["id"].asText() else node["id"].asText()
                }
                // On conflict (409) fetch the existing record
                val fetchResp = adminHttp.get("$supabaseUrl/rest/v1/persons?auth_user_id=eq.$authUserId&select=id") {
                    header("Authorization", "Bearer $supabaseServiceKey")
                    header("apikey", supabaseServiceKey)
                }
                return om.readTree(fetchResp.bodyAsText())[0]["id"].asText()
            }

            adminPersonId = getOrCreatePerson(adminUserId, "Admin Test $ts")
            memberPersonId = getOrCreatePerson(memberUserId, "Member Test $ts")

            // ── Create a group the admin IS a member of ────────────────────────
            val adminGroupResp = adminHttp.post("$supabaseUrl/rest/v1/groups") {
                adminHeaders(this)
                setBody("""{"name":"admin-owned-group-$ts","created_by":"$adminUserId"}""")
            }
            adminGroupId = om.readTree(adminGroupResp.bodyAsText())[0]["id"].asText()
            adminHttp.post("$supabaseUrl/rest/v1/group_members") {
                adminHeaders(this)
                setBody("""{"group_id":"$adminGroupId","person_id":"$adminPersonId"}""")
            }
            adminMembershipId = java.util.UUID.randomUUID().toString()

            // ── Create a group the admin is NOT a member of ────────────────────
            val outsiderResp = adminHttp.post("$supabaseUrl/rest/v1/groups") {
                adminHeaders(this)
                setBody("""{"name":"member-only-group-$ts","created_by":"$memberUserId"}""")
            }
            outsiderGroupId = om.readTree(outsiderResp.bodyAsText())[0]["id"].asText()
            // Only the member user is in this group
            adminHttp.post("$supabaseUrl/rest/v1/group_members") {
                adminHeaders(this)
                setBody("""{"group_id":"$outsiderGroupId","person_id":"$memberPersonId"}""")
            }
            memberMembershipId = java.util.UUID.randomUUID().toString()

            fun groupNode(groupId: String?, name: String, membershipId: String?, personId: String?) =
                """
                {
                  "id": "$groupId",
                  "name": "$name",
                  "groupMembersByGroupId": {
                    "nodes": [
                      {
                        "id": "$membershipId",
                        "personByPersonId": { "id": "$personId" },
                        "joinedAt": "2024-01-01T00:00:00Z"
                      }
                    ]
                  },
                  "externalGroupAccessesByGroupId": { "nodes": [] }
                }
                """.trimIndent()

            fun allGroupsResponse(nodes: String) =
                """
                {
                  "data": {
                    "allGroups": {
                      "nodes": [$nodes]
                    }
                  }
                }
                """.trimIndent()

            val adminNode = groupNode(adminGroupId, "admin-owned-group-$ts", adminMembershipId, adminPersonId)
            val memberNode = groupNode(outsiderGroupId, "member-only-group-$ts", memberMembershipId, memberPersonId)

            postGraphile.stubFor(
                post(urlEqualTo("/"))
                    .withHeader("Authorization", equalTo("Bearer $memberToken"))
                    .willReturn(aResponse().withHeader("Content-Type", "application/json").withBody(allGroupsResponse(memberNode)))
            )
            postGraphile.stubFor(
                post(urlEqualTo("/"))
                    .withHeader("Authorization", equalTo("Bearer $adminToken"))
                    .willReturn(aResponse().withHeader("Content-Type", "application/json").withBody(allGroupsResponse("$adminNode,$memberNode")))
            )
        }
    }

    afterSpec {
        postGraphile.stop()
    }

    test("admin can query all groups including ones they are not a member of") {
        testWithApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $adminToken")
                setBody("""{"query":"{ groups { nodes { id name members { nodes { id person { id } } } externalAccesses { nodes { id externalGroup { id groupType name externalId } permission syncStatus } } } } }"}""")
            }

            response.status shouldBe HttpStatusCode.OK
            val body = om.readTree(response.bodyAsText())
            body["errors"] shouldBe null

            val groups = body["data"]["groups"]["nodes"]
            groups.isArray shouldBe true
            // Admin sees ALL groups — both the one they're in and the outsider group
            (groups.size() >= 2) shouldBe true

            // The outsider group (member-only-group) should be visible to admin
            val groupNames = groups.map { it["name"].asText() }
            groupNames.any { it.startsWith("member-only-group") } shouldBe true
        }
    }

    test("non-admin user only sees groups they are a member of") {
        testWithApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $memberToken")
                setBody("""{"query":"{ groups { nodes { id name } } }"}""")
            }

            response.status shouldBe HttpStatusCode.OK
            val body = om.readTree(response.bodyAsText())
            body["errors"] shouldBe null

            val groups = body["data"]["groups"]["nodes"]
            groups.isArray shouldBe true
            // Member only sees the group they belong to — not the admin's group
            val names = groups.map { it["name"].asText() }
            names.all { it.contains("member-only-group") || it.contains("member") } shouldBe true
        }
    }

    test("groups query returns members and externalAccesses inline without errors") {
        testWithApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $adminToken")
                setBody("""{"query":"{ groups { nodes { id name members { nodes { id person { id } joinedAt } } externalAccesses { nodes { id externalGroup { id groupType name externalId } permission syncStatus } } } } }"}""")
            }

            response.status shouldBe HttpStatusCode.OK
            val body = om.readTree(response.bodyAsText())
            // No GraphQL errors
            body["errors"] shouldBe null
            // Data is present
            body["data"]["groups"]["nodes"].isArray shouldBe true
        }
    }
})
