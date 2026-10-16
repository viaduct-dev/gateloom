@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example

import com.example.config.DelegatingTenantCodeInjector
import com.example.config.KoinTenantCodeInjector
import com.example.config.appModule
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.any
import com.github.tomakehurst.wiremock.client.WireMock.containing
import com.github.tomakehurst.wiremock.client.WireMock.post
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
import viaduct.api.types.OffsetCursor
import viaduct.service.api.spi.SharedTenantModuleInjectorFactory
import viaduct.service.SchemaScopeInfo
import viaduct.service.ViaductBuilder

/**
 * Integration tests for DbClient — verifies the shape of requests forwarded to the
 * pg_graphql db upstream (WireMocked) by making real GraphQL requests through the
 * Viaduct stack.
 *
 * Requires a running local Supabase instance (`supabase start`).
 *
 * What these tests cover:
 *  - Fragment spread structure: forwarded query uses `{ ...Main }` syntax
 *  - Empty projection handling: a synthetic __typename does not trigger an upstream fetch
 *  - Field selection precision: only the fields present in the client query are forwarded
 *  - groupById variable forwarding: the UUID is passed as a `$id` variable, not inline
 *  - Db error propagation: an upstream `errors` response surfaces as a GraphQL error
 */
class DbClientIntegrationTest : FunSpec({
    val om = jacksonObjectMapper()

    val supabaseUrl = System.getenv("SUPABASE_URL") ?: "http://127.0.0.1:54321"
    val supabaseAnonKey = System.getenv("SUPABASE_ANON_KEY")
        ?: "sb_publishable_ACJWlzQHlZjBrEguHvfOxg_3BJgxAaH"
    val supabaseServiceKey = System.getenv("SUPABASE_SERVICE_ROLE_KEY")
        ?: "sb_secret_N7UND0UgjKTVK-Uodkm0Hg_xSvEMPvz"
    // GoTrue's admin API needs a legacy JWT Bearer token and rejects the opaque key above;
    // PostgREST needs the opposite — apikey only, no Authorization header. See KAN-16.
    val supabaseServiceJwt = System.getenv("SUPABASE_SERVICE_ROLE_JWT") ?: supabaseServiceKey

    val dbUpstream = WireMockServer(0).also { it.start() }

    val cracInjector = DelegatingTenantCodeInjector()
    val scopes = listOf(
        SchemaScopeInfo.Scoped("public", setOf("public")),
        SchemaScopeInfo.Scoped("default", setOf("default", "public")),
        SchemaScopeInfo.Scoped("github", setOf("default", "github", "public")),
        SchemaScopeInfo.Scoped("asana", setOf("default", "asana", "public")),
        SchemaScopeInfo.Scoped("discord", setOf("default", "discord", "public")),
        SchemaScopeInfo.Scoped("google", setOf("default", "google", "public")),
        SchemaScopeInfo.Scoped("admin", setOf("default", "github", "asana", "discord", "google", "admin", "public")),
    )

    val viaduct = ViaductBuilder()
        .withTenantModuleInjectorFactory(SharedTenantModuleInjectorFactory(cracInjector))
        .withScopedSchemas(scopes)
        .build()

    val koin = koinApplication {
        slf4jLogger()
        modules(appModule(supabaseUrl, supabaseAnonKey, dbUpstream.baseUrl()))
    }.koin.also { cracInjector.delegate = KoinTenantCodeInjector(it) }

    var accessToken: String? = null
    var userId: String? = null
    var bootstrapGroupId: String? = null
    val ts = System.currentTimeMillis()
    val testEmail = "db-client-test-$ts@example.com"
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
                header("Authorization", "Bearer $supabaseServiceJwt")
                header("apikey", supabaseServiceKey)
                contentType(ContentType.Application.Json)
                setBody("""{"app_metadata":{"is_admin":true}}""")
            }
            supabaseClient.auth.signInWith(Email) { email = testEmail; password = testPassword }
            accessToken = supabaseClient.auth.currentAccessTokenOrNull()
            accessToken shouldNotBe null

            // Grant TenantAsset(default): EDITOR so createGroup and groupById pass RLS
            val personResp = adminHttp.get("$supabaseUrl/rest/v1/persons?auth_user_id=eq.$userId&select=_uuid_id") {
                header("Accept-Profile", "core")
                header("Content-Profile", "core")
                header("apikey", supabaseServiceKey)
            }
            val personId = om.readTree(personResp.bodyAsText())[0]["_uuid_id"].asText()

            val groupResp = adminHttp.post("$supabaseUrl/rest/v1/groups") {
                header("Accept-Profile", "core")
                header("Content-Profile", "core")
                header("apikey", supabaseServiceKey)
                header("Prefer", "return=representation")
                contentType(ContentType.Application.Json)
                setBody("""{"name":"db-test-bootstrap-$ts","created_by":"$userId"}""")
            }
            val groupId = om.readTree(groupResp.bodyAsText())[0]["_uuid_id"].asText()
            bootstrapGroupId = java.util.Base64.getEncoder()
                .encodeToString("Group:$groupId".toByteArray())

            adminHttp.post("$supabaseUrl/rest/v1/group_members") {
                header("Accept-Profile", "core")
                header("Content-Profile", "core")
                header("apikey", supabaseServiceKey)
                header("Prefer", "return=representation")
                contentType(ContentType.Application.Json)
                setBody("""{"group_id":"$groupId","person_id":"$personId"}""")
            }

            val taResp = adminHttp.get("$supabaseUrl/rest/v1/tenant_assets?tenant_name=eq.default&select=_uuid_id") {
                header("Accept-Profile", "core")
                header("Content-Profile", "core")
                header("apikey", supabaseServiceKey)
            }
            val tenantAssetId = om.readTree(taResp.bodyAsText())[0]["_uuid_id"].asText()

            adminHttp.post("$supabaseUrl/rest/v1/tenant_asset_policies") {
                header("Accept-Profile", "core")
                header("Content-Profile", "core")
                header("apikey", supabaseServiceKey)
                header("Prefer", "return=representation")
                contentType(ContentType.Application.Json)
                setBody("""{"tenant_asset_id":"$tenantAssetId","group_id":"$groupId","permission":"EDITOR"}""")
            }
        }
    }

    afterSpec {
        dbUpstream.stop()
        adminHttp.close()
    }

    val wireGroupUuid = "00000000-0000-0000-0000-000000000001"

    fun stubDbUpstream(
        responseBody: String? = null,
        pageResponseBody: String? = null,
    ) {
        val encodedWireGroupId = java.util.Base64.getEncoder()
            .encodeToString("Group:$wireGroupUuid".toByteArray())
        dbUpstream.resetMappings()
        dbUpstream.stubFor(
            any(urlEqualTo("/"))
                .atPriority(10)
                .willReturn(
                    aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody(pageResponseBody ?: """{"data":{"groupCollection":{"edges":[{"cursor":"cursor-1","node":{"uuidId":"$wireGroupUuid"}}],"pageInfo":{"hasNextPage":false,"hasPreviousPage":false,"startCursor":"cursor-1","endCursor":"cursor-1"}}}}""")
                )
        )
        dbUpstream.stubFor(
            post(urlEqualTo("/"))
                .atPriority(1)
                .withRequestBody(containing("groupCollection(filter:"))
                .willReturn(
                aResponse()
                    .withHeader("Content-Type", "application/json")
                    .withBody(responseBody ?: """{"data":{"groupCollection":{"edges":[{"node":{"uuidId":"$wireGroupUuid","id":"$encodedWireGroupId","name":"Test","description":"Description"}}]}}}""")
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

    suspend fun <T> withRealPgGraphqlApp(
        block: suspend ApplicationTestBuilder.() -> T,
    ): T {
        val realKoin = koinApplication {
            slf4jLogger()
            modules(appModule(supabaseUrl, supabaseAnonKey, "$supabaseUrl/rest/v1/rpc/gateloom_graphql"))
        }.koin
        cracInjector.delegate = KoinTenantCodeInjector(realKoin)
        return try {
            var result: T? = null
            testApplication {
                application {
                    configureApplication(
                        supabaseUrl = supabaseUrl,
                        supabaseKey = supabaseAnonKey,
                        configurationComplete = true,
                        viaduct = viaduct,
                        cracInjector = cracInjector,
                        koin = realKoin,
                    )
                }
                result = block()
            }
            @Suppress("UNCHECKED_CAST")
            result as T
        } finally {
            cracInjector.delegate = KoinTenantCodeInjector(koin)
            realKoin.close()
        }
    }

    // ── Fragment structure ──────────────────────────────────────────────────────

    test("forwarded query uses fragment spread syntax") {
        stubDbUpstream()
        dbUpstream.resetRequests()

        testWithApp {
            client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody("""{"query":"{ groups { nodes { id name } } }"}""")
            }
        }

        val requests = dbUpstream.findAll(postRequestedFor(urlEqualTo("/")))
        requests shouldHaveSize 2
        val nodeRequest = requests.single { it.bodyAsString.contains("groupCollection(filter:") }
        val query = om.readTree(nodeRequest.bodyAsString)["query"].asText()
        // The outer query field must delegate to the fragment via a spread
        query shouldContain "...Main"
        // The fragment definition itself must be present
        query shouldContain "fragment Main on"
    }

    test("groups translate Viaduct offset cursors into provider offsets") {
        val cursor = OffsetCursor.fromOffset(0).value
        stubDbUpstream()
        dbUpstream.resetRequests()

        testWithApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody(
                    """{"query":"{ groups(first: 1, after: \"$cursor\") { edges { cursor } pageInfo { hasNextPage endCursor } } }"}"""
                )
            }
            val body = om.readTree(response.bodyAsText())
            body["errors"] shouldBe null
            body["data"]["groups"]["edges"][0]["cursor"].asText() shouldBe OffsetCursor.fromOffset(1).value
            body["data"]["groups"]["pageInfo"]["hasNextPage"].asBoolean() shouldBe false
            body["data"]["groups"]["pageInfo"]["endCursor"].asText() shouldBe OffsetCursor.fromOffset(1).value
        }

        val request = dbUpstream.findAll(postRequestedFor(urlEqualTo("/")))
            .single { it.bodyAsString.contains("groupCollection(first:") }
        val forwarded = om.readTree(request.bodyAsString)
        forwarded["query"].asText() shouldContain "first: 1"
        forwarded["query"].asText() shouldContain "offset: 1"
    }

    test("myGroups preserves the connection arguments") {
        val cursor = OffsetCursor.fromOffset(0).value
        stubDbUpstream()
        dbUpstream.resetRequests()

        testWithApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody(
                    """{"query":"{ myGroups(first: 1, after: \"$cursor\") { edges { cursor } pageInfo { hasNextPage endCursor } } }"}"""
                )
            }
            val body = om.readTree(response.bodyAsText())
            body["errors"] shouldBe null
            body["data"]["myGroups"]["edges"][0]["cursor"].asText() shouldBe OffsetCursor.fromOffset(1).value
            body["data"]["myGroups"]["pageInfo"]["endCursor"].asText() shouldBe OffsetCursor.fromOffset(1).value
        }

        val request = dbUpstream.findAll(postRequestedFor(urlEqualTo("/")))
            .single { it.bodyAsString.contains("groupCollection(first:") }
        val forwarded = om.readTree(request.bodyAsString)
        forwarded["query"].asText() shouldContain "first: 1"
        forwarded["query"].asText() shouldContain "offset: 1"
    }

    test("groups translates backward bounds into a provider slice") {
        val cursor = OffsetCursor.fromOffset(3).value
        stubDbUpstream()
        dbUpstream.resetRequests()

        testWithApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody(
                    """{"query":"{ groups(last: 1, before: \"$cursor\") { edges { cursor } pageInfo { hasPreviousPage startCursor } } }"}"""
                )
            }
            val body = om.readTree(response.bodyAsText())
            body["errors"] shouldBe null
        }

        val request = dbUpstream.findAll(postRequestedFor(urlEqualTo("/")))
            .single { it.bodyAsString.contains("groupCollection(first:") }
        val forwarded = om.readTree(request.bodyAsString)
        forwarded["query"].asText() shouldContain "first: 1"
        forwarded["query"].asText() shouldContain "offset: 2"
    }

    test("hydrates all group nodes through one native batch db request") {
        val secondUuid = "00000000-0000-0000-0000-000000000002"
        val secondId = java.util.Base64.getEncoder()
            .encodeToString("Group:$secondUuid".toByteArray())
        val firstId = java.util.Base64.getEncoder()
            .encodeToString("Group:$wireGroupUuid".toByteArray())
        stubDbUpstream(
            responseBody = """
                {"data":{"groupCollection":{"edges":[
                  {"node":{"uuidId":"$wireGroupUuid","id":"$firstId","name":"First"}},
                  {"node":{"uuidId":"$secondUuid","id":"$secondId","name":"Second"}}
                ]}}}
            """.trimIndent(),
            pageResponseBody = """
                {"data":{"groupCollection":{"edges":[
                  {"cursor":"cursor-1","node":{"uuidId":"$wireGroupUuid"}},
                  {"cursor":"cursor-2","node":{"uuidId":"$secondUuid"}}
                ],"pageInfo":{"hasNextPage":false,"hasPreviousPage":false,"startCursor":"cursor-1","endCursor":"cursor-2"}}}}
            """.trimIndent(),
        )
        dbUpstream.resetRequests()

        testWithApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody("""{"query":"{ groups { edges { node { id name } } } }"}""")
            }
            val body = om.readTree(response.bodyAsText())
            body["errors"] shouldBe null
            body["data"]["groups"]["edges"].size() shouldBe 2
            body["data"]["groups"]["edges"][1]["node"]["name"].asText() shouldBe "Second"
        }

        val requests = dbUpstream.findAll(postRequestedFor(urlEqualTo("/")))
        requests shouldHaveSize 2
        requests.count { it.bodyAsString.contains("uuidId: {in:") } shouldBe 1
        requests.count { it.bodyAsString.contains("uuidId: {eq:") } shouldBe 0
    }

    test("hydrates different nodes and edges.node selections independently") {
        stubDbUpstream()
        dbUpstream.resetRequests()

        testWithApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody(
                    """{"query":"{ groups { nodes { id name } edges { node { id description } cursor } } }"}"""
                )
            }
            val body = om.readTree(response.bodyAsText())
            body["errors"] shouldBe null
            body["data"]["groups"]["nodes"][0]["name"].asText() shouldBe "Test"
            body["data"]["groups"]["edges"][0]["node"]["description"].asText() shouldBe
                "Description"
        }

        val requests = dbUpstream.findAll(postRequestedFor(urlEqualTo("/")))
        requests.filter { it.bodyAsString.contains("uuidId: {in:") }.size shouldBe 2
    }

    // ── Empty projection handling ────────────────────────────────────────────────

    test("__typename-only owned fragment resolves without fetching the db") {
        dbUpstream.resetRequests()

        testWithApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody("""{"query":"{ groups { __typename } }"}""")
            }
            val body = om.readTree(response.bodyAsText())
            body["errors"] shouldBe null
            body["data"]["groups"]["__typename"].asText() shouldBe "GroupCollection"
        }

        val requests = dbUpstream.findAll(postRequestedFor(urlEqualTo("/")))
        requests shouldHaveSize 0
    }

    // ── Field selection precision ───────────────────────────────────────────────

    test("only selected fields are forwarded — extra fields are absent") {
        stubDbUpstream()
        dbUpstream.resetRequests()

        testWithApp {
            client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                // select id and name only — description is intentionally omitted
                setBody("""{"query":"{ groups { nodes { id name } } }"}""")
            }
        }

        val requests = dbUpstream.findAll(postRequestedFor(urlEqualTo("/")))
        requests shouldHaveSize 2
        val nodeRequest = requests.single { it.bodyAsString.contains("groupCollection(filter:") }
        val query = om.readTree(nodeRequest.bodyAsString)["query"].asText()
        query shouldContain "id"
        query shouldContain "name"
        query shouldNotContain "description"
    }

    test("additional selected fields are forwarded") {
        stubDbUpstream()
        dbUpstream.resetRequests()

        testWithApp {
            client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody("""{"query":"{ groups { nodes { id name description } } }"}""")
            }
        }

        val requests = dbUpstream.findAll(postRequestedFor(urlEqualTo("/")))
        requests shouldHaveSize 2
        val nodeRequest = requests.single { it.bodyAsString.contains("groupCollection(filter:") }
        val query = om.readTree(nodeRequest.bodyAsString)["query"].asText()
        query shouldContain "description"
    }

    test("nested aliases keep their own selections and pagination") {
        val cursor = OffsetCursor.fromOffset(0).value
        withRealPgGraphqlApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody(
                    """{"query":"{ group(id: \"$bootstrapGroupId\") { full: members(first: 1) { nodes { id person { id displayName } } edges { cursor node { id joinedAt } } pageInfo { hasNextPage endCursor } } empty: members(first: 1, after: \"$cursor\") { nodes { id } edges { cursor } pageInfo { hasNextPage } } } }"}"""
                )
            }
            val body = om.readTree(response.bodyAsText())
            body["errors"]?.let { error(body.toPrettyString()) }
            val group = body["data"]["group"]
            group["full"]["nodes"].size() shouldBe 1
            group["full"]["edges"].size() shouldBe 1
            group["full"]["nodes"][0]["id"] shouldBe group["full"]["edges"][0]["node"]["id"]
            group["full"]["nodes"][0]["person"]["id"].asText().isNotBlank() shouldBe true
            group["full"]["edges"][0]["node"]["joinedAt"].isTextual shouldBe true
            group["empty"]["nodes"].size() shouldBe 0
            group["empty"]["edges"].size() shouldBe 0
            group["empty"]["pageInfo"]["hasNextPage"].asBoolean() shouldBe false
        }
    }

    test("an invalid nested alias does not fail another alias of the same group") {
        withRealPgGraphqlApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody(
                    """{"query":"{ ok: group(id: \"$bootstrapGroupId\") { members(first: 1) { nodes { id } } } bad: group(id: \"$bootstrapGroupId\") { members(first: 0) { nodes { id } } } }"}"""
                )
            }
            val body = om.readTree(response.bodyAsText())
            body["data"]["ok"]["members"]["nodes"].size() shouldBe 1
            body["data"]["bad"].isNull shouldBe true
            body["errors"].size() shouldBe 1
            body["errors"][0]["path"][0].asText() shouldBe "bad"
        }
    }

    test("list lookups read every provider page and keep their pending filter") {
        val ids = listOf("00000000-0000-0000-0000-000000000011", "00000000-0000-0000-0000-000000000012")
        val encoded = ids.map { java.util.Base64.getEncoder().encodeToString("OnboardingRequest:$it".toByteArray()) }
        fun page(index: Int, more: Boolean) =
            """{"data":{"onboardingRequestCollection":{"edges":[{"cursor":"provider-page-$index","node":{"uuidId":"${ids[index]}"}}],"pageInfo":{"hasNextPage":$more,"endCursor":"provider-page-$index"}}}}"""
        dbUpstream.resetMappings()
        dbUpstream.stubFor(post(urlEqualTo("/"))
            .atPriority(2).withRequestBody(containing("ViaductLookup"))
            .willReturn(aResponse().withHeader("Content-Type", "application/json").withBody(page(0, true))))
        dbUpstream.stubFor(post(urlEqualTo("/"))
            .atPriority(1).withRequestBody(containing("ViaductLookup"))
            .withRequestBody(containing("after:"))
            .willReturn(aResponse().withHeader("Content-Type", "application/json").withBody(page(1, false))))
        dbUpstream.stubFor(post(urlEqualTo("/"))
            .atPriority(10).willReturn(aResponse().withHeader("Content-Type", "application/json").withBody(
                """{"data":{"onboardingRequestCollection":{"edges":[${ids.mapIndexed { i, id -> """{"node":{"uuidId":"$id","id":"${encoded[i]}"}}""" }.joinToString(",")}]}}}"""
            )))
        dbUpstream.resetRequests()
        testWithApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody("""{"query":"{ pendingOnboardingRequests { id } }"}""")
            }
            val body = om.readTree(response.bodyAsText())
            body["errors"]?.let { error(body.toPrettyString()) }
            body["data"]["pendingOnboardingRequests"].map { it["id"].asText() } shouldBe encoded
        }
        val lookups = dbUpstream.findAll(postRequestedFor(urlEqualTo("/")))
            .filter { it.bodyAsString.contains("ViaductLookup") }
        lookups shouldHaveSize 2
        lookups.forEach { request ->
            om.readTree(request.bodyAsString)["variables"]["lookupFilter"]["status"]["eq"].asText() shouldBe "PENDING"
        }
        lookups.count { om.readTree(it.bodyAsString)["query"].asText().contains("after: \"provider-page-0\"") } shouldBe 1
    }

    test("real pg graphql response maps through Viaduct selection and GRT") {
        withRealPgGraphqlApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody(
                    """
                    {"query":"{ group(id: \"$bootstrapGroupId\") { id name members { edges { node { person { id displayName } } } } } }"}
                    """.trimIndent()
                )
            }
            val body = om.readTree(response.bodyAsText())
            body["errors"]?.let { error(body.toPrettyString()) }
            val group = body["data"]["group"]
            group["name"].asText() shouldBe "db-test-bootstrap-$ts"
            group["id"].asText().isNotBlank() shouldBe true
            group["members"]["edges"][0]["node"]["person"]["displayName"] shouldNotBe null
        }
    }

    test("real pg graphql connection response preserves edges, cursors, and nested pages") {
        withRealPgGraphqlApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody(
                    """
                    {"query":"{ myGroups(first: 1) { nodes { id name } edges { cursor node { id name members(first: 1) { edges { cursor node { person { id displayName } } } pageInfo { hasNextPage hasPreviousPage startCursor endCursor } } } } pageInfo { hasNextPage hasPreviousPage startCursor endCursor } } }"}
                    """.trimIndent()
                )
            }
            val body = om.readTree(response.bodyAsText())
            body["errors"]?.let { error(body.toPrettyString()) }

            val groups = body["data"]["myGroups"]
            groups["edges"].size() shouldBe 1
            groups["nodes"].size() shouldBe 1
            groups["edges"][0]["cursor"].asText() shouldNotBe ""
            groups["edges"][0]["node"]["id"].asText() shouldNotBe ""
            groups["nodes"][0]["id"].asText() shouldBe groups["edges"][0]["node"]["id"].asText()
            (groups["pageInfo"]["endCursor"].isTextual || groups["pageInfo"]["endCursor"].isNull) shouldBe true

            val members = groups["edges"][0]["node"]["members"]
            members["edges"].isArray shouldBe true
            members["pageInfo"]["hasNextPage"].isBoolean shouldBe true
            if (members["edges"].size() > 0) {
                members["edges"][0]["cursor"].asText() shouldNotBe ""
                members["edges"][0]["node"]["person"]["id"].asText() shouldNotBe ""
            }
        }
    }

    // ── groupById variable forwarding ───────────────────────────────────────────

    test("groupById forwards uuid in a dollar-ids batch variable, not inline") {
        // GroupQueryResolver checks the group exists in Postgres before consulting the
        // db, so a real row is required — a fabricated UUID would short-circuit
        // before the db upstream is ever called.
        val testGroupUuid = om.readTree(
            runBlocking {
                adminHttp.post("$supabaseUrl/rest/v1/groups") {
                header("Accept-Profile", "core")
                header("Content-Profile", "core")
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
        stubDbUpstream("""{"data":{"groupCollection":{"edges":[{"node":{"uuidId":"$testGroupUuid","id":"$encodedId","name":"Test","description":null,"createdBy":"u","status":"ACTIVE","createdAt":"2024-01-01T00:00:00Z","updatedAt":"2024-01-01T00:00:00Z","members":{"edges":[]},"externalAccesses":{"edges":[]}}}]}}}""")
        dbUpstream.resetRequests()

        testWithApp {
            client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody("""{"query":"{ group(id: \"$encodedId\") { id name } }"}""")
            }
        }

        val requests = dbUpstream.findAll(postRequestedFor(urlEqualTo("/")))
        requests shouldHaveSize 1
        val forwarded = om.readTree(requests[0].bodyAsString)
        val query = forwarded["query"].asText()
        val variables = forwarded["variables"]

        // The UUID must travel as a batch variable, not be inlined into the query string
        query shouldContain "\$ids"
        query shouldContain "groupCollection"
        variables["ids"][0].asText() shouldBe testGroupUuid
    }

    // ── Error propagation ───────────────────────────────────────────────────────

    test("upstream errors response surfaces as a GraphQL error") { // db error propagation
        dbUpstream.resetMappings()
        dbUpstream.stubFor(
            any(urlEqualTo("/")).willReturn(
                aResponse()
                    .withHeader("Content-Type", "application/json")
                    .withBody("""{"errors":[{"message":"relation \"groups\" does not exist"}]}""")
            )
        )
        dbUpstream.resetRequests()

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
