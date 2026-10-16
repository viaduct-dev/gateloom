package com.example

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.example.config.DelegatingTenantCodeInjector
import com.example.config.KoinTenantCodeInjector
import com.example.config.appModule
import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.any
import com.github.tomakehurst.wiremock.client.WireMock.containing
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.options
import com.github.tomakehurst.wiremock.extension.ResponseDefinitionTransformerV2
import com.github.tomakehurst.wiremock.http.ResponseDefinition
import com.github.tomakehurst.wiremock.stubbing.ServeEvent
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.kotest.assertions.json.shouldContainJsonKey
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.config.*
import io.ktor.server.testing.*
import kotlinx.coroutines.runBlocking
import org.koin.dsl.koinApplication
import org.koin.logger.slf4jLogger
import viaduct.service.api.spi.SharedTenantModuleInjectorFactory
import viaduct.service.SchemaScopeInfo
import viaduct.service.ViaductBuilder

/**
 * Integration test for GraphQL authentication with Supabase.
 *
 * This test requires a running local Supabase instance.
 * Run `supabase start` before executing this test.
 */
class GraphQLAuthenticationIntegrationTest : FunSpec({
    val objectMapper = jacksonObjectMapper()

    // Test credentials
    val testEmail = "test-${System.currentTimeMillis()}@example.com"
    val testPassword = "testPassword123!"

    // Supabase configuration from environment or defaults
    val supabaseUrl = System.getenv("SUPABASE_URL") ?: "http://127.0.0.1:54321"
    val supabaseAnonKey = System.getenv("SUPABASE_ANON_KEY")
        ?: "sb_publishable_ACJWlzQHlZjBrEguHvfOxg_3BJgxAaH"

    // Initialize Viaduct and Koin (mirrors CracMain Phase 1)
    val cracInjector = DelegatingTenantCodeInjector()

    val scopes = listOf(
        SchemaScopeInfo.Scoped("public", setOf("public")),
        SchemaScopeInfo.Scoped("default", setOf("default", "public")),
        SchemaScopeInfo.Scoped("github", setOf("default", "github", "public")),
        SchemaScopeInfo.Scoped("asana", setOf("default", "asana", "public")),
        SchemaScopeInfo.Scoped("discord", setOf("default", "discord", "public")),
        SchemaScopeInfo.Scoped("google", setOf("default", "google", "public")),
        SchemaScopeInfo.Scoped("admin", setOf("default", "github", "asana", "discord", "google", "admin", "public"))
    )

    val viaduct = ViaductBuilder()
        .withTenantModuleInjectorFactory(SharedTenantModuleInjectorFactory(cracInjector))
        .withScopedSchemas(scopes)
        .build()

    // Create a Supabase client for test user authentication
    val supabaseClient = createSupabaseClient(
        supabaseUrl = supabaseUrl,
        supabaseKey = supabaseAnonKey
    ) {
        install(Auth)
    }

    val postGraphile = WireMockServer(
        options()
            .dynamicPort()
            .extensions(GroupLookupResponseTransformer()),
    ).also { it.start() }

    val koin = koinApplication {
        slf4jLogger()
        modules(appModule(supabaseUrl, supabaseAnonKey, postGraphile.baseUrl()))
    }.koin.also { cracInjector.delegate = KoinTenantCodeInjector(it) }

    var accessToken: String? = null

    val supabaseServiceKey = System.getenv("SUPABASE_SERVICE_ROLE_KEY")
        ?: "sb_secret_N7UND0UgjKTVK-Uodkm0Hg_xSvEMPvz"
    // GoTrue's admin API needs a legacy JWT Bearer token and rejects the opaque key above;
    // PostgREST needs the opposite — apikey only, no Authorization header. See KAN-16.
    val supabaseServiceJwt = System.getenv("SUPABASE_SERVICE_ROLE_JWT") ?: supabaseServiceKey

    // Collection fragments alias pg_graphql's edges field so response restoration can
    // distinguish it from an ordinary domain field named "edges".
    postGraphile.stubFor(
        any(urlEqualTo("/"))
            .atPriority(10)
            .willReturn(
            aResponse()
                .withHeader("Content-Type", "application/json")
                .withBody("""
                    {
                      "data": {
                        "groupCollection": {
                          "edges": [
                            {
                              "cursor": "cursor-1",
                              "node": {
                                "uuidId": "00000000-0000-0000-0000-000000000000"
                              }
                            }
                          ],
                          "pageInfo": {
                            "hasNextPage": false,
                            "hasPreviousPage": false,
                            "startCursor": "cursor-1",
                            "endCursor": "cursor-1"
                          }
                        }
                      }
                    }
                """.trimIndent())
        )
    )

    // Single-row lookups construct the connection wrapper directly rather than translating a
    // collection fragment, so their root response retains pg_graphql's literal "edges" key.
    postGraphile.stubFor(
        post(urlEqualTo("/"))
            .atPriority(1)
            .withRequestBody(containing("groupCollection(filter:"))
            .willReturn(
                aResponse()
                    .withTransformers(GroupLookupResponseTransformer.NAME)
            )
    )

    beforeSpec {
        // Create and authenticate a test user, then promote to admin so createGroup passes.
        // createGroup requires TenantAsset(default): EDITOR; admin satisfies that constraint.
        runBlocking {
            try {
                supabaseClient.auth.signUpWith(Email) {
                    email = testEmail
                    password = testPassword
                }
                supabaseClient.auth.signInWith(Email) {
                    email = testEmail
                    password = testPassword
                }
                accessToken = supabaseClient.auth.currentAccessTokenOrNull()
                println("Test user authenticated: $testEmail")
                println("Access token obtained: ${accessToken?.take(20)}...")
            } catch (e: Exception) {
                println("Failed to create test user: ${e.message}")
                println("Attempting to sign in with existing user...")
                try {
                    supabaseClient.auth.signInWith(Email) {
                        email = testEmail
                        password = testPassword
                    }
                    accessToken = supabaseClient.auth.currentAccessTokenOrNull()
                    println("Signed in with existing user: $testEmail")
                } catch (signInError: Exception) {
                    println("Failed to sign in: ${signInError.message}")
                    throw Exception("Could not authenticate test user", signInError)
                }
            }

            // Grant TenantAsset(default): EDITOR to the test user via service role.
            // createGroup requires has_tenant_permission('default', 'EDITOR') — admin alone is not enough.
            // We do this by creating a group, adding the user to it, and granting EDITOR on the default tenant asset.
            val userId = supabaseClient.auth.currentUserOrNull()?.id
            if (userId != null) {
                val adminHttp = io.ktor.client.HttpClient(io.ktor.client.engine.cio.CIO)
                val om = com.fasterxml.jackson.module.kotlin.jacksonObjectMapper()
                val adminHeaders = fun io.ktor.client.request.HttpRequestBuilder.() {
                    header("apikey", supabaseServiceKey)
                    header("Prefer", "return=representation")
                    contentType(ContentType.Application.Json)
                }

                adminHttp.put("$supabaseUrl/auth/v1/admin/users/$userId") {
                    header("Authorization", "Bearer $supabaseServiceJwt")
                    header("apikey", supabaseServiceKey)
                    contentType(ContentType.Application.Json)
                    setBody("""{"app_metadata":{"is_admin":true}}""")
                }

                supabaseClient.auth.signInWith(Email) {
                    email = testEmail
                    password = testPassword
                }
                accessToken = supabaseClient.auth.currentAccessTokenOrNull()

                // Resolve person_id for this auth user (auto-created by trigger on sign-up)
                val personResp = adminHttp.get("$supabaseUrl/rest/v1/persons?auth_user_id=eq.$userId&select=_uuid_id") {
                header("Accept-Profile", "core")
                header("Content-Profile", "core")
                    header("apikey", supabaseServiceKey)
                }
                val personId = om.readTree(personResp.bodyAsText())[0]["_uuid_id"].asText()

                // Create a bootstrap group for this test user
                val groupResp = adminHttp.post("$supabaseUrl/rest/v1/groups") {
                header("Accept-Profile", "core")
                header("Content-Profile", "core")
                    adminHeaders()
                    setBody("""{"name":"test-editor-group","created_by":"$userId"}""")
                }
                val groupId = om.readTree(groupResp.bodyAsText())[0]["_uuid_id"].asText()

                // Add person to group
                adminHttp.post("$supabaseUrl/rest/v1/group_members") {
                header("Accept-Profile", "core")
                header("Content-Profile", "core")
                    adminHeaders()
                    setBody("""{"group_id":"$groupId","person_id":"$personId"}""")
                }

                // Look up the default tenant_asset id
                val taResp = adminHttp.get("$supabaseUrl/rest/v1/tenant_assets?tenant_name=eq.default&select=_uuid_id") {
                header("Accept-Profile", "core")
                header("Content-Profile", "core")
                    header("apikey", supabaseServiceKey)
                }
                val tenantAssetId = om.readTree(taResp.bodyAsText())[0]["_uuid_id"].asText()

                // Grant EDITOR on default tenant to the group
                adminHttp.post("$supabaseUrl/rest/v1/tenant_asset_policies") {
                header("Accept-Profile", "core")
                header("Content-Profile", "core")
                    adminHeaders()
                    setBody("""{"tenant_asset_id":"$tenantAssetId","group_id":"$groupId","permission":"EDITOR"}""")
                }

                println("Test user granted TenantAsset(default): EDITOR via group $groupId")
            }
        }
    }

    // Helper function to create a test client with the application configured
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

    test("GraphQL request without authentication should return 401") {
        testWithApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                setBody("""
                    {
                        "query": "{ groups { nodes { id name } } }"
                    }
                """.trimIndent())
            }

            response.status shouldBe HttpStatusCode.Unauthorized
            val body = response.bodyAsText()
            body shouldContain "Authorization header required"
        }
    }

    test("GraphQL request with invalid token should return 401") {
        testWithApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer invalid-token-12345")
                setBody("""
                    {
                        "query": "{ groups { nodes { id name } } }"
                    }
                """.trimIndent())
            }

            response.status shouldBe HttpStatusCode.Unauthorized
            val body = response.bodyAsText()
            body shouldContain "Invalid or expired token"
        }
    }

    test("GraphQL request with valid token should succeed") {
        accessToken shouldNotBe null

        testWithApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody("""
                    {
                        "query": "{ groups { nodes { id name description } } }"
                    }
                """.trimIndent())
            }

            response.status shouldBe HttpStatusCode.OK
            val body = response.bodyAsText()
            println("GraphQL Response: $body")

            // Should have a data field (might be empty array, but should succeed)
            body shouldContainJsonKey "data"
            body shouldContainJsonKey "data.groups"
        }
    }

    test("GraphQL introspection with valid token should work") {
        accessToken shouldNotBe null

        testWithApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody("""
                    {
                        "query": "{ __schema { queryType { name } mutationType { name } } }"
                    }
                """.trimIndent())
            }

            response.status shouldBe HttpStatusCode.OK
            val body = response.bodyAsText()

            body shouldContainJsonKey "data.__schema.queryType.name"
            body shouldContainJsonKey "data.__schema.mutationType.name"
            body shouldContain "Query"
            body shouldContain "Mutation"
        }
    }

    test("Create group with valid token should succeed") {
        accessToken shouldNotBe null

        testWithApp {
            // Create a checkbox group
            val groupResponse = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody("""
                    {
                        "query": "mutation CreateGroup(${'$'}name: String!, ${'$'}description: String) { createGroup(input: { name: ${'$'}name, description: ${'$'}description }) { group { id name description createdBy createdAt } userErrors { message code } } }",
                        "variables": {
                            "name": "Test Group from Integration Test",
                            "description": "Testing group creation with authentication"
                        }
                    }
                """.trimIndent())
            }

            val groupBody = groupResponse.bodyAsText()
            println("Create group response: $groupBody")

            groupResponse.status shouldBe HttpStatusCode.OK
            groupBody shouldContainJsonKey "data.createGroup"
            groupBody shouldContainJsonKey "data.createGroup.group.id"
            groupBody shouldContain "Test Group from Integration Test"
        }
    }

    test("db query forwards exactly the requested fields") {
        accessToken shouldNotBe null
        postGraphile.resetRequests()

        testWithApp {
            client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody("""{"query":"{ groups { nodes { id name } } }"}""")
            }
        }

        val requests = postGraphile.findAll(postRequestedFor(urlEqualTo("/")))
        requests.size shouldBe 2
        val body = requests.single {
            it.bodyAsString.contains("groupCollection(filter:")
        }.bodyAsString
        // The forwarded query must contain exactly the fields selected — no more, no less.
        body shouldContain "id"
        body shouldContain "name"
        // description was not selected, so it must not appear in the db query
        body.shouldNotContain("description")
    }

    afterSpec {
        postGraphile.stop()
        // Cleanup: sign out
        runBlocking {
            try {
                supabaseClient.auth.signOut()
                println("Test user signed out")
            } catch (e: Exception) {
                println("Failed to sign out: ${e.message}")
            }
        }
    }
})

private class GroupLookupResponseTransformer : ResponseDefinitionTransformerV2 {
    override fun getName(): String = NAME

    override fun transform(serveEvent: ServeEvent): ResponseDefinition {
        val uuid = UUID_PATTERN.find(serveEvent.request.bodyAsString)?.value ?: ZERO_UUID
        val encodedId = java.util.Base64.getEncoder()
            .encodeToString("Group:$uuid".toByteArray())
        return com.github.tomakehurst.wiremock.client.WireMock.aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody(
                """
                {
                  "data": {
                    "groupCollection": {
                      "edges": [
                        {
                          "cursor": "cursor-1",
                          "node": {
                            "uuidId": "$uuid",
                            "id": "$encodedId",
                            "name": "Test Group from Integration Test",
                            "description": "Testing group creation with authentication",
                            "createdBy": "test-user",
                            "status": "ACTIVE",
                            "createdAt": "2024-01-01T00:00:00Z",
                            "updatedAt": "2024-01-01T00:00:00Z",
                            "members": { "_viaduct_nodes": [] },
                            "externalAccesses": { "_viaduct_nodes": [] }
                          }
                        }
                      ],
                      "pageInfo": {
                        "hasNextPage": false,
                        "hasPreviousPage": false,
                        "startCursor": "cursor-1",
                        "endCursor": "cursor-1"
                      }
                    }
                  }
                }
                """.trimIndent(),
            )
            .build()
    }

    companion object {
        const val NAME = "group-lookup-response"
        private const val ZERO_UUID = "00000000-0000-0000-0000-000000000000"
        private val UUID_PATTERN = Regex(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-" +
                "[0-9a-fA-F]{4}-[0-9a-fA-F]{12}",
        )
    }
}
