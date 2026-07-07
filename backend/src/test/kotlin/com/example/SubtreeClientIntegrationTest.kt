package com.example

import com.example.config.DelegatingTenantCodeInjector
import com.example.config.KoinTenantCodeInjector
import com.example.config.appModule
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.any
import com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.createSupabaseClient
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlinx.coroutines.runBlocking
import org.koin.dsl.koinApplication
import org.koin.logger.slf4jLogger
import viaduct.service.api.spi.SharedTenantModuleBootstrapper
import viaduct.service.SchemaScopeInfo
import viaduct.service.runtime.SchemaConfiguration
import viaduct.service.ViaductBuilder

/**
 * Integration tests for SubtreeClient — verifies the shape of requests forwarded to the
 * pg_graphql subtree upstream (WireMocked) by making real GraphQL requests through the
 * Viaduct stack.
 *
 * Requires a running local Supabase instance (`supabase start`).
 *
 * What these tests cover:
 *  - Fragment spread structure: forwarded query uses `{ ...Main }` syntax
 *  - __typename exclusion: Viaduct injects __typename internally but it must not appear in
 *    the fragment sent upstream
 *  - Field selection precision: only the fields present in the client query are forwarded
 *  - groupById variable forwarding: the UUID is passed as a `$id` variable, not inline
 *  - Subtree error propagation: an upstream `errors` response surfaces as a GraphQL error
 */
class SubtreeClientIntegrationTest : FunSpec({
    val om = jacksonObjectMapper()

    val supabaseUrl = System.getenv("SUPABASE_URL") ?: "http://127.0.0.1:54321"
    val supabaseAnonKey = System.getenv("SUPABASE_ANON_KEY")
        ?: "sb_publishable_ACJWlzQHlZjBrEguHvfOxg_3BJgxAaH"
    val supabaseServiceKey = System.getenv("SUPABASE_SERVICE_ROLE_KEY")
        ?: "sb_secret_N7UND0UgjKTVK-Uodkm0Hg_xSvEMPvz"

    val subtreeUpstream = WireMockServer(0).also { it.start() }

    val cracInjector = DelegatingTenantCodeInjector()
    val scopes = listOf(
        SchemaScopeInfo("public",  setOf("public")),
        SchemaScopeInfo("default", setOf("default", "public")),
        SchemaScopeInfo("github",  setOf("default", "github", "public")),
        SchemaScopeInfo("asana",   setOf("default", "asana",  "public")),
        SchemaScopeInfo("discord", setOf("default", "discord", "public")),
        SchemaScopeInfo("google",  setOf("default", "google", "public")),
        SchemaScopeInfo("admin",   setOf("default", "github", "asana", "discord", "google", "admin", "public")),
    ).map { SchemaConfiguration.ScopeConfig(it.schemaId.id, it.scopesToApply ?: emptySet()) }

    val viaduct = ViaductBuilder()
        .withTenantModuleBootstrapper(SharedTenantModuleBootstrapper(cracInjector))
        .withSchemaConfiguration(SchemaConfiguration.fromResources(scopes = scopes.toSet()))
        .build()

    val koin = koinApplication {
        slf4jLogger()
        modules(appModule(supabaseUrl, supabaseAnonKey, subtreeUpstream.baseUrl()))
    }.koin.also { cracInjector.delegate = KoinTenantCodeInjector(it) }

    var accessToken: String? = null
    var userId: String? = null
    val ts = System.currentTimeMillis()
    val testEmail = "subtree-client-test-$ts@example.com"
    val testPassword = "TestPassword123!"
    val adminHttp = io.ktor.client.HttpClient(io.ktor.client.engine.cio.CIO)

    beforeSpec {
        runBlocking {
            val supabaseClient = createSupabaseClient(supabaseUrl, supabaseAnonKey) { install(Auth) }
            supabaseClient.auth.signUpWith(Email) { email = testEmail; password = testPassword }
            supabaseClient.auth.signInWith(Email) { email = testEmail; password = testPassword }
            userId = supabaseClient.auth.currentUserOrNull()!!.id

            // Promote to admin so the groups query is unrestricted
            adminHttp.put("$supabaseUrl/auth/v1/admin/users/$userId") {
                header("Authorization", "Bearer $supabaseServiceKey")
                header("apikey", supabaseServiceKey)
                contentType(ContentType.Application.Json)
                setBody("""{"app_metadata":{"is_admin":true}}""")
            }
            supabaseClient.auth.signInWith(Email) { email = testEmail; password = testPassword }
            accessToken = supabaseClient.auth.currentAccessTokenOrNull()
            accessToken shouldNotBe null

            // Grant TenantAsset(default): EDITOR so createGroup and groupById pass RLS
            val personResp = adminHttp.get("$supabaseUrl/rest/v1/persons?auth_user_id=eq.$userId&select=id") {
                header("Authorization", "Bearer $supabaseServiceKey")
                header("apikey", supabaseServiceKey)
            }
            val personId = om.readTree(personResp.bodyAsText())[0]["id"].asText()

            val groupResp = adminHttp.post("$supabaseUrl/rest/v1/groups") {
                header("Authorization", "Bearer $supabaseServiceKey")
                header("apikey", supabaseServiceKey)
                header("Prefer", "return=representation")
                contentType(ContentType.Application.Json)
                setBody("""{"name":"subtree-test-bootstrap-$ts","created_by":"$userId"}""")
            }
            val groupId = om.readTree(groupResp.bodyAsText())[0]["_uuid_id"].asText()

            adminHttp.post("$supabaseUrl/rest/v1/group_members") {
                header("Authorization", "Bearer $supabaseServiceKey")
                header("apikey", supabaseServiceKey)
                header("Prefer", "return=representation")
                contentType(ContentType.Application.Json)
                setBody("""{"group_id":"$groupId","person_id":"$personId"}""")
            }

            val taResp = adminHttp.get("$supabaseUrl/rest/v1/tenant_assets?tenant_name=eq.default&select=id") {
                header("Authorization", "Bearer $supabaseServiceKey")
                header("apikey", supabaseServiceKey)
            }
            val tenantAssetId = om.readTree(taResp.bodyAsText())[0]["id"].asText()

            adminHttp.post("$supabaseUrl/rest/v1/tenant_asset_policies") {
                header("Authorization", "Bearer $supabaseServiceKey")
                header("apikey", supabaseServiceKey)
                header("Prefer", "return=representation")
                contentType(ContentType.Application.Json)
                setBody("""{"tenant_asset_id":"$tenantAssetId","group_id":"$groupId","permission":"EDITOR"}""")
            }
        }
    }

    afterSpec {
        subtreeUpstream.stop()
        adminHttp.close()
    }

    fun stubSubtreeUpstream(responseBody: String) {
        subtreeUpstream.stubFor(
            any(urlEqualTo("/")).willReturn(
                aResponse()
                    .withHeader("Content-Type", "application/json")
                    .withBody(responseBody)
            )
        )
    }

    fun testWithApp(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        application {
            configureApplication(
                supabaseUrl = supabaseUrl,
                supabaseKey = supabaseAnonKey,
                configurationComplete = true,
                viaduct = viaduct,
                cracInjector = cracInjector,
                koin = koin,
            )
        }
        block()
    }

    // ── Fragment structure ──────────────────────────────────────────────────────

    test("forwarded query uses fragment spread syntax") {
        stubSubtreeUpstream("""{"data":{"groupCollection":{"edges":[]}}}""")
        subtreeUpstream.resetRequests()

        testWithApp {
            client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody("""{"query":"{ groups { nodes { id name } } }"}""")
            }
        }

        val requests = subtreeUpstream.findAll(postRequestedFor(urlEqualTo("/")))
        requests shouldHaveSize 1
        val query = om.readTree(requests[0].bodyAsString)["query"].asText()
        // The outer query field must delegate to the fragment via a spread
        query shouldContain "...Main"
        // The fragment definition itself must be present
        query shouldContain "fragment Main on"
    }

    // ── __typename exclusion ────────────────────────────────────────────────────

    test("__typename is not forwarded upstream") {
        stubSubtreeUpstream("""{"data":{"groupCollection":{"edges":[]}}}""")
        subtreeUpstream.resetRequests()

        testWithApp {
            client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody("""{"query":"{ groups { nodes { id name } } }"}""")
            }
        }

        val requests = subtreeUpstream.findAll(postRequestedFor(urlEqualTo("/")))
        requests shouldHaveSize 1
        val query = om.readTree(requests[0].bodyAsString)["query"].asText()
        query shouldNotContain "__typename"
    }

    // ── Field selection precision ───────────────────────────────────────────────

    test("only selected fields are forwarded — extra fields are absent") {
        stubSubtreeUpstream("""{"data":{"groupCollection":{"edges":[]}}}""")
        subtreeUpstream.resetRequests()

        testWithApp {
            client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                // select id and name only — description is intentionally omitted
                setBody("""{"query":"{ groups { nodes { id name } } }"}""")
            }
        }

        val requests = subtreeUpstream.findAll(postRequestedFor(urlEqualTo("/")))
        requests shouldHaveSize 1
        val query = om.readTree(requests[0].bodyAsString)["query"].asText()
        query shouldContain "id"
        query shouldContain "name"
        query shouldNotContain "description"
    }

    test("additional selected fields are forwarded") {
        stubSubtreeUpstream("""{"data":{"groupCollection":{"edges":[]}}}""")
        subtreeUpstream.resetRequests()

        testWithApp {
            client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody("""{"query":"{ groups { nodes { id name description } } }"}""")
            }
        }

        val requests = subtreeUpstream.findAll(postRequestedFor(urlEqualTo("/")))
        requests shouldHaveSize 1
        val query = om.readTree(requests[0].bodyAsString)["query"].asText()
        query shouldContain "description"
    }

    // ── groupById variable forwarding ───────────────────────────────────────────

    test("groupById forwards uuid as a dollar-id variable, not inline") {
        // GroupQueryResolver checks the group exists in Postgres before consulting the
        // subtree, so a real row is required — a fabricated UUID would short-circuit
        // before the subtree upstream is ever called.
        val testGroupUuid = om.readTree(
            runBlocking {
                adminHttp.post("$supabaseUrl/rest/v1/groups") {
                    header("Authorization", "Bearer $supabaseServiceKey")
                    header("apikey", supabaseServiceKey)
                    header("Prefer", "return=representation")
                    contentType(ContentType.Application.Json)
                    setBody("""{"name":"groupbyid-test-$ts","created_by":"$userId"}""")
                }.bodyAsText()
            }
        )[0]["_uuid_id"].asText()
        val encodedId = java.util.Base64.getEncoder().encodeToString("Group:$testGroupUuid".toByteArray())

        // pg_graphql has no dedicated "by id" field — a single-row lookup is a groupCollection
        // query filtered by uuidId, wrapped in the same edges/node shape as a list query.
        stubSubtreeUpstream("""{"data":{"groupCollection":{"edges":[{"node":{"id":"$encodedId","name":"Test","description":null,"createdBy":"u","status":"ACTIVE","createdAt":"2024-01-01T00:00:00Z","updatedAt":"2024-01-01T00:00:00Z","members":{"edges":[]},"externalAccesses":{"edges":[]}}}]}}}""")
        subtreeUpstream.resetRequests()

        testWithApp {
            client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody("""{"query":"{ group(id: \"$encodedId\") { id name } }"}""")
            }
        }

        val requests = subtreeUpstream.findAll(postRequestedFor(urlEqualTo("/")))
        requests shouldHaveSize 1
        val forwarded = om.readTree(requests[0].bodyAsString)
        val query = forwarded["query"].asText()
        val variables = forwarded["variables"]

        // The UUID must travel as a variable, not be inlined into the query string
        query shouldContain "\$id"
        query shouldContain "groupCollection"
        variables["id"].asText() shouldBe testGroupUuid
    }

    // ── Error propagation ───────────────────────────────────────────────────────

    test("upstream errors response surfaces as a GraphQL error") { // subtree error propagation
        subtreeUpstream.stubFor(
            any(urlEqualTo("/")).willReturn(
                aResponse()
                    .withHeader("Content-Type", "application/json")
                    .withBody("""{"errors":[{"message":"relation \"groups\" does not exist"}]}""")
            )
        )
        subtreeUpstream.resetRequests()

        testWithApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody("""{"query":"{ groups { nodes { id } } }"}""")
            }

            // The Ktor layer returns 200 with a GraphQL-level errors entry
            response.status shouldBe HttpStatusCode.OK
            val body = response.bodyAsText()
            body shouldContain "errors"
        }
    }
})
