package com.example

import com.example.checkers.AdminCheckerExecutorFactory

import com.example.config.DelegatingTenantCodeInjector
import com.example.config.KoinTenantCodeInjector
import com.example.config.appModule
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.any
import com.github.tomakehurst.wiremock.client.WireMock.containing
import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath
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
import viaduct.service.api.spi.SharedTenantModuleInjectorFactory
import viaduct.service.SchemaScopeInfo
import viaduct.service.ViaductBuilder
import viaduct.api.types.OffsetCursor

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
    // pg_graphql needs the opposite — apikey only, no Authorization header. See KAN-16.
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
        .withCheckerExecutorFactoryCreator { AdminCheckerExecutorFactory() }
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
    val adminClient = SupabaseService(supabaseUrl, supabaseAnonKey, adminHttp)
        .createServiceClient(adminHttp)
        ?: error("Service-role client is required")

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
            val groupId = adminClient.createGroup("db-test-bootstrap-$ts", null, userId.toString()).id
            bootstrapGroupId = java.util.Base64.getEncoder()
                .encodeToString("Group:$groupId".toByteArray())

            val tenantAssetId = adminClient.getTenantAssetByName("default")!!.id
            adminClient.createTenantAssetPolicy(tenantAssetId, groupId, "EDITOR")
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
            modules(appModule(supabaseUrl, supabaseAnonKey, "$supabaseUrl/graphql/v1"))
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

    test("groups expose Viaduct cursors and page info") {
        stubDbUpstream()
        dbUpstream.resetRequests()
        val afterCursor = OffsetCursor.fromOffset(0).value

        testWithApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody(
                    """{"query":"{ groups(first: 1, after: \"$afterCursor\") { edges { cursor } pageInfo { hasNextPage endCursor } } }"}"""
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
        forwarded["query"].asText().replace(Regex("\\s+"), "") shouldContain "first:1,offset:1"
    }

    test("myGroups preserves the connection arguments") {
        stubDbUpstream()
        dbUpstream.resetRequests()
        val afterCursor = OffsetCursor.fromOffset(0).value

        testWithApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody(
                    """{"query":"{ myGroups(first: 1, after: \"$afterCursor\") { edges { cursor } pageInfo { hasNextPage endCursor } } }"}"""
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
        forwarded["query"].asText().replace(Regex("\\s+"), "") shouldContain "first:1,offset:1"
    }

    test("groups translates backward Viaduct bounds to database offsets") {
        stubDbUpstream()
        dbUpstream.resetRequests()
        val beforeCursor = OffsetCursor.fromOffset(3).value

        testWithApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody(
                    """{"query":"{ groups(last: 1, before: \"$beforeCursor\") { edges { cursor } pageInfo { hasPreviousPage startCursor } } }"}"""
                )
            }
            val body = om.readTree(response.bodyAsText())
            body["errors"] shouldBe null
        }

        val request = dbUpstream.findAll(postRequestedFor(urlEqualTo("/")))
            .single { it.bodyAsString.contains("groupCollection(first:") }
        val forwarded = om.readTree(request.bodyAsString)
        forwarded["query"].asText().replace(Regex("\\s+"), "") shouldContain "first:1,offset:2"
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

    test("hydrates nodes and edges with their separately owned selections") {
        stubDbUpstream()
        dbUpstream.stubFor(
            post(urlEqualTo("/"))
                .atPriority(0)
                .withRequestBody(containing("{description}"))
                .willReturn(aResponse().withHeader("Content-Type", "application/json").withBody(
                    """{"data":{"groupCollection":{"edges":[{"node":{"uuidId":"$wireGroupUuid","description":"Description"}}]}}}""",
                )),
        )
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
        requests.count { it.bodyAsString.contains("uuidId: {in:") } shouldBe 2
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

    test("nested compatibility nodes resolve through independently filtered parent pages") {
        val secondUuid = "00000000-0000-0000-0000-000000000002"
        val memberUuid = "00000000-0000-0000-0000-000000000003"
        val firstId = java.util.Base64.getEncoder()
            .encodeToString("Group:$wireGroupUuid".toByteArray())
        val secondId = java.util.Base64.getEncoder()
            .encodeToString("Group:$secondUuid".toByteArray())
        val memberId = java.util.Base64.getEncoder()
            .encodeToString("GroupMember:$memberUuid".toByteArray())

        dbUpstream.resetMappings()
        dbUpstream.stubFor(
            post(urlEqualTo("/"))
                .atPriority(1)
                .withRequestBody(containing("groupCollection(first:"))
                .willReturn(
                    aResponse().withHeader("Content-Type", "application/json").withBody(
                        """{"data":{"groupCollection":{"edges":[
                          {"cursor":"g-1","node":{"uuidId":"$wireGroupUuid"}},
                          {"cursor":"g-2","node":{"uuidId":"$secondUuid"}}
                        ],"pageInfo":{"hasNextPage":false,"hasPreviousPage":false,"startCursor":"g-1","endCursor":"g-2"}}}}"""
                    ),
                ),
        )
        listOf(wireGroupUuid to true, secondUuid to false).forEach { (parentId, hasMember) ->
            val edges = if (hasMember) """[{"cursor":"m-1","node":{"uuidId":"$memberUuid"}}]""" else "[]"
            dbUpstream.stubFor(
                post(urlEqualTo("/"))
                    .atPriority(0)
                    .withRequestBody(matchingJsonPath("$.variables.id", equalTo(parentId)))
                    .willReturn(aResponse().withHeader("Content-Type", "application/json").withBody(
                        """{"data":{"groupCollection":{"edges":[{"node":{"members":{
                          "edges":$edges,"pageInfo":{"hasNextPage":false,"endCursor":null}
                        }}}]}}}""",
                    )),
            )
        }
        dbUpstream.stubFor(
            post(urlEqualTo("/"))
                .atPriority(1)
                .withRequestBody(containing("\"ids\""))
                .willReturn(
                    aResponse().withHeader("Content-Type", "application/json").withBody(
                        """{"data":{"groupCollection":{"edges":[
                          {"node":{"uuidId":"$wireGroupUuid","id":"$firstId","members":{"_viaduct_nodes":[
                            {"node":{"uuidId":"$memberUuid"}}
                          ]}}},
                          {"node":{"uuidId":"$secondUuid","id":"$secondId","members":{"_viaduct_nodes":[]}}}
                        ]}}}"""
                    ),
                ),
        )
        dbUpstream.stubFor(
            post(urlEqualTo("/"))
                .atPriority(1)
                .withRequestBody(containing("groupMemberCollection"))
                .willReturn(
                    aResponse().withHeader("Content-Type", "application/json").withBody(
                        """{"data":{"groupMemberCollection":{"edges":[
                          {"node":{"uuidId":"$memberUuid","id":"$memberId"}}
                        ]}}}"""
                    ),
                ),
        )
        dbUpstream.stubFor(
            any(urlEqualTo("/"))
                .atPriority(10)
                .willReturn(
                    aResponse().withHeader("Content-Type", "application/json").withBody(
                        """{"data":{"groupCollection":{"edges":[]}}}"""
                    ),
                ),
        )
        dbUpstream.resetRequests()

        testWithApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody(
                    """{"query":"{ groups { edges { node { id members { nodes { id } } } } } }"}"""
                )
            }
            val body = om.readTree(response.bodyAsText())
            body["errors"] shouldBe null
            body["data"]["groups"]["edges"][0]["node"]["members"]["nodes"][0]["id"]
                .asText() shouldBe memberId
        }

        val nestedRequests = dbUpstream.findAll(postRequestedFor(urlEqualTo("/")))
            .count { it.bodyAsString.contains("members(first:") }
        nestedRequests shouldBe 2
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

    test("mutation input passes through db client and returns its typed payload") {
        val personId = runBlocking {
            adminClient.createPerson("Mutation member $ts", "mutation-member-$ts@example.com").id
        }
        val encodedPersonId = java.util.Base64.getEncoder()
            .encodeToString("Person:$personId".toByteArray())

        withRealPgGraphqlApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                setBody(
                    """
                    {"query":"mutation { addGroupMember(input: { groupId: \"$bootstrapGroupId\", personId: \"$encodedPersonId\" }) { userErrors { message } groupMember { id person { id } } } }"}
                    """.trimIndent()
                )
            }
            val body = om.readTree(response.bodyAsText())
            body["errors"]?.let { error(body.toPrettyString()) }
            if (body["data"]["addGroupMember"]["userErrors"].size() != 0) {
                error(body.toPrettyString())
            }
            body["data"]["addGroupMember"]["groupMember"]["id"].asText() shouldNotBe ""
            body["data"]["addGroupMember"]["groupMember"]["person"]["id"].asText() shouldBe encodedPersonId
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
        val testGroupUuid = runBlocking {
            adminClient.createGroup("groupbyid-test-$ts", null, userId.toString()).id
        }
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
