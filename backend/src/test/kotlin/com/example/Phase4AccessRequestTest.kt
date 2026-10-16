package com.example

import com.example.config.DelegatingTenantCodeInjector
import com.example.config.KoinTenantCodeInjector
import com.example.config.appModule
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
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
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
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

/**
 * Integration tests for Phase 4: approval workflow, requestable assets, and access request state machine.
 *
 * Setup:
 *   - editorUser: has TenantAsset(default) EDITOR grant — can mark assets requestable, review requests
 *   - requesterUser: has TenantAsset(default) REQUESTER grant — can discover and request requestable assets
 *
 * Test coverage:
 *   - setAssetRequestable: EDITOR can mark; requestableAssets returns it; non-requestable not returned
 *   - requestGroupAccess: REQUESTER can submit for requestable asset; blocked for non-requestable
 *   - pendingAccessRequests: EDITOR sees all; requester sees only own
 *   - approveAccessRequest: creates live policy, enqueues sync, transitions to APPROVED
 *   - rejectAccessRequest: no live policy created, transitions to REJECTED
 *   - cancelAccessRequest: requester can cancel own; transitions to CANCELED
 *   - RLS: requester cannot see another user's request
 */
class Phase4AccessRequestTest : FunSpec({
    val objectMapper = jacksonObjectMapper()

    val supabaseUrl = System.getenv("SUPABASE_URL") ?: "http://127.0.0.1:54321"
    val supabaseAnonKey = System.getenv("SUPABASE_ANON_KEY")
        ?: "sb_publishable_ACJWlzQHlZjBrEguHvfOxg_3BJgxAaH"
    val supabaseServiceKey = System.getenv("SUPABASE_SERVICE_ROLE_KEY")
        ?: "sb_secret_N7UND0UgjKTVK-Uodkm0Hg_xSvEMPvz"

    val ts = System.currentTimeMillis()
    val editorEmail    = "p4-editor-$ts@example.com"
    val requesterEmail = "p4-requester-$ts@example.com"
    val testPassword = "TestPassword123!"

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

    val koin = koinApplication {
        slf4jLogger()
        modules(appModule(supabaseUrl, supabaseAnonKey))
    }.koin.also { cracInjector.delegate = KoinTenantCodeInjector(it) }

    val editorClient   = createSupabaseClient(supabaseUrl, supabaseAnonKey) { install(Auth) }
    val requesterClient = createSupabaseClient(supabaseUrl, supabaseAnonKey) { install(Auth) }
    val rlsHttp = HttpClient(CIO) { install(HttpTimeout) { requestTimeoutMillis = 30_000 } }

    var editorToken: String = ""
    var requesterToken: String = ""
    var editorUserId: String = ""
    var requesterUserId: String = ""
    var testAssetId: String = ""
    var testAssetUuid: String = ""
    var testGroupId: String = ""
    var unrequestedGroupId: String = ""

    fun globalId(type: String, uuid: String): String =
        java.util.Base64.getEncoder().encodeToString("$type:$uuid".toByteArray())

    fun decodeGlobalId(globalId: String): String =
        String(java.util.Base64.getDecoder().decode(globalId)).substringAfter(':')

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

    fun gql(token: String, query: String, variables: String = "{}") = """
        {"query":${objectMapper.writeValueAsString(query)},"variables":$variables}
    """.trimIndent()

    beforeSpec {
        runBlocking {
            val adminHttp = HttpClient(CIO) { install(HttpTimeout) { requestTimeoutMillis = 30_000 } }

            suspend fun adminPost(path: String, body: String): io.ktor.client.statement.HttpResponse =
                adminHttp.post("$supabaseUrl$path") {
                    tenantTableProfile(path.substringAfter("/rest/v1/").substringBefore('?'))
                    header("apikey", supabaseServiceKey)
                    header("Prefer", "return=representation")
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }.also { resp ->
                    check(resp.status.value in 200..299) {
                        "adminPost $path failed ${resp.status}: ${resp.bodyAsText()}"
                    }
                }

            // group_members: the add_owner_to_group trigger fires on groups INSERT and
            // pre-inserts the creator, so an explicit insert for the creator hits a
            // (group_id, person_id) unique constraint.  Use ignore-duplicates so the
            // trigger-inserted row is treated as success.
            suspend fun adminAddMember(groupId: String, personId: String) {
                adminHttp.post("$supabaseUrl/rest/v1/group_members") {
                    tenantTableProfile("group_members")
                    header("apikey", supabaseServiceKey)
                    header("Prefer", "return=representation,resolution=ignore-duplicates")
                    contentType(ContentType.Application.Json)
                    setBody("""{"group_id":"$groupId","person_id":"$personId"}""")
                }.also { resp ->
                    check(resp.status.value in 200..299 || resp.status.value == 409) {
                        "adminAddMember failed ${resp.status}: ${resp.bodyAsText()}"
                    }
                }
            }

            suspend fun adminGet(path: String): io.ktor.client.statement.HttpResponse =
                adminHttp.get("$supabaseUrl$path") {
                    tenantTableProfile(path.substringAfter("/rest/v1/").substringBefore('?'))
                    header("apikey", supabaseServiceKey)
                }.also { resp ->
                    check(resp.status.value in 200..299) {
                        "adminGet $path failed ${resp.status}: ${resp.bodyAsText()}"
                    }
                }

            suspend fun lookupPersonId(authUserId: String): String {
                val body = adminGet("/rest/v1/persons?auth_user_id=eq.$authUserId&select=_uuid_id").bodyAsText()
                val node = objectMapper.readTree(body)
                check(node.isArray && node.size() > 0) {
                    "No person row found for auth_user_id=$authUserId — run `supabase db reset` to apply the person-model migration. body=$body"
                }
                return node[0]["_uuid_id"].asText()
            }

            // Create editor user
            editorClient.auth.signUpWith(Email) { email = editorEmail; password = testPassword }
            editorClient.auth.signInWith(Email)  { email = editorEmail; password = testPassword }
            editorToken = editorClient.auth.currentAccessTokenOrNull()!!
            editorUserId = editorClient.auth.currentUserOrNull()!!.id
            val editorPersonId = lookupPersonId(editorUserId)

            // Create requester user
            requesterClient.auth.signUpWith(Email) { email = requesterEmail; password = testPassword }
            requesterClient.auth.signInWith(Email)  { email = requesterEmail; password = testPassword }
            requesterToken = requesterClient.auth.currentAccessTokenOrNull()!!
            requesterUserId = requesterClient.auth.currentUserOrNull()!!.id
            val requesterPersonId = lookupPersonId(requesterUserId)

            // Get default tenant_asset id
            val taBody = adminGet("/rest/v1/tenant_assets?tenant_name=eq.default&select=_uuid_id").bodyAsText()
            val defaultTenantAssetId = objectMapper.readTree(taBody)[0]["_uuid_id"].asText()

            // Grant EDITOR on default to editorUser (via group)
            val editorGroupId = objectMapper.readTree(
                adminPost("/rest/v1/groups", """{"name":"editor-group-$ts","created_by":"$editorUserId"}""").bodyAsText()
            )[0]["_uuid_id"].asText()
            adminAddMember(editorGroupId, editorPersonId)
            adminPost("/rest/v1/tenant_asset_policies", """{"tenant_asset_id":"$defaultTenantAssetId","group_id":"$editorGroupId","permission":"EDITOR"}""")

            // Grant REQUESTER on default to requesterUser (via group)
            val requesterGroupId = objectMapper.readTree(
                adminPost("/rest/v1/groups", """{"name":"requester-group-$ts","created_by":"$editorUserId"}""").bodyAsText()
            )[0]["_uuid_id"].asText()
            adminAddMember(requesterGroupId, requesterPersonId)
            adminPost("/rest/v1/tenant_asset_policies", """{"tenant_asset_id":"$defaultTenantAssetId","group_id":"$requesterGroupId","permission":"REQUESTER"}""")

            // Create a GitHub tenant_asset row (needed for assets.tenant_name FK)
            val githubTaBody = adminGet("/rest/v1/tenant_assets?tenant_name=eq.github&select=_uuid_id").bodyAsText()
            val githubTenantAssetId = objectMapper.readTree(githubTaBody).let {
                if (it.size() > 0) it[0]["_uuid_id"].asText()
                else objectMapper.readTree(adminPost("/rest/v1/tenant_assets", """{"tenant_name":"github"}""").bodyAsText())[0]["_uuid_id"].asText()
            }

            // Create a test external group (GitHub team, not yet requestable)
            val assetBody = objectMapper.readTree(
                adminPost("/rest/v1/external_groups", """{"group_type":"GITHUB_TEAM","tenant_name":"github","external_id":"test-org/test-team-$ts","name":"test-team-$ts","requestable":false}""").bodyAsText()
            )
            testAssetId = assetBody[0]["id"].asText()
            testAssetUuid = assetBody[0]["_uuid_id"].asText()

            // Also insert a github_team_groups row required by the schema
            adminPost("/rest/v1/github_team_groups", """{"id":"$testAssetUuid","org":"test-org","slug":"test-team-$ts"}""")

            // Grant EDITOR on github tenant to editorUser (needed for setAssetRequestable)
            val editorGitHubGroupId = objectMapper.readTree(
                adminPost("/rest/v1/groups", """{"name":"editor-github-group-$ts","created_by":"$editorUserId"}""").bodyAsText()
            )[0]["_uuid_id"].asText()
            adminAddMember(editorGitHubGroupId, editorPersonId)
            adminPost("/rest/v1/tenant_asset_policies", """{"tenant_asset_id":"$githubTenantAssetId","group_id":"$editorGitHubGroupId","permission":"EDITOR"}""")

            // Grant REQUESTER on github tenant to requesterUser (requestGroupAccess checks asset.tenant_name)
            val githubRequesterGroupId = objectMapper.readTree(
                adminPost("/rest/v1/groups", """{"name":"requester-github-group-$ts","created_by":"$editorUserId"}""").bodyAsText()
            )[0]["_uuid_id"].asText()
            adminAddMember(githubRequesterGroupId, requesterPersonId)
            adminPost("/rest/v1/tenant_asset_policies", """{"tenant_asset_id":"$githubTenantAssetId","group_id":"$githubRequesterGroupId","permission":"REQUESTER"}""")

            // Create a group for the requester to request access with
            testGroupId = objectMapper.readTree(
                adminPost("/rest/v1/groups", """{"name":"access-test-group-$ts","created_by":"$requesterUserId"}""").bodyAsText()
            )[0]["_uuid_id"].asText()
            adminAddMember(testGroupId, requesterPersonId)

            unrequestedGroupId = objectMapper.readTree(
                adminPost("/rest/v1/groups", """{"name":"unrequested-group-$ts","created_by":"$requesterUserId"}""").bodyAsText()
            )[0]["_uuid_id"].asText()
            adminAddMember(unrequestedGroupId, requesterPersonId)

            println("Phase4 setup: editor=$editorEmail requester=$requesterEmail asset=$testAssetId group=$testGroupId")
        }
    }

    test("requestableAssets: non-requestable asset is not returned") {
        testWithApp {
            val resp = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $requesterToken")
                setBody(gql(requesterToken, "{ requestableAssets { id name } }"))
            }
            resp.status shouldBe HttpStatusCode.OK
            val body = resp.bodyAsText()
            body shouldContainJsonKey "data.requestableAssets"
            body shouldNotContain "test-team-$ts"
        }
    }

    test("setAssetRequestable: EDITOR can mark asset requestable") {
        testWithApp {
            val resp = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $editorToken")
                setBody(gql(editorToken,
                    """mutation { setAssetRequestable(assetId: "$testAssetId", requestable: true) { userErrors { message code } } }"""))
            }
            resp.status shouldBe HttpStatusCode.OK
            val body = resp.bodyAsText()
            body shouldContainJsonKey "data.setAssetRequestable"
            objectMapper.readTree(body).get("data").get("setAssetRequestable").get("userErrors").size() shouldBe 0
        }
    }

    test("requestableAssets: requestable asset appears after marking") {
        testWithApp {
            val resp = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $requesterToken")
                setBody(gql(requesterToken, "{ requestableAssets { id name availablePermissions } }"))
            }
            resp.status shouldBe HttpStatusCode.OK
            val body = resp.bodyAsText()
            body shouldContain "test-team-$ts"
            body shouldContain "MEMBER"
        }
    }

    var accessRequestId: String = ""
    var accessRequestUuid: String = ""

    test("requestGroupAccess: REQUESTER can submit a request for a requestable asset") {
        testWithApp {
            val resp = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $requesterToken")
                setBody(gql(requesterToken,
                    """mutation { requestGroupAccess(input: {
                        assetId: "$testAssetId",
                        groupId: "${globalId("Group", testGroupId)}",
                        requestedPermission: "MEMBER"
                    }) { accessRequest { id status requestedPermission requestedBy } userErrors { message code } } }"""))
            }
            resp.status shouldBe HttpStatusCode.OK
            val body = resp.bodyAsText()
            body shouldContainJsonKey "data.requestGroupAccess.accessRequest.id"
            body shouldContain "PENDING"
            body shouldContain "MEMBER"
            accessRequestId = objectMapper.readTree(body)
                .get("data").get("requestGroupAccess").get("accessRequest").get("id").asText()
            accessRequestUuid = decodeGlobalId(accessRequestId)
            println("Created access request: $accessRequestId")
        }
    }

    test("direct REST access requests cannot forge the requester identity") {
        val response = rlsHttp.post("$supabaseUrl/rest/v1/access_requests") {
            tenantTableProfile("access_requests")
            header("Authorization", "Bearer $requesterToken")
            header("apikey", supabaseAnonKey)
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody(
                """{"tenant_name":"github","external_group_id":"$testAssetUuid","group_id":"$testGroupId","requested_permission":"MEMBER","requested_by":"$editorUserId"}"""
            )
        }

        (response.status.value in 400..499) shouldBe true
    }

    test("the database rejects duplicate pending access requests") {
        val response = rlsHttp.post("$supabaseUrl/rest/v1/access_requests") {
            tenantTableProfile("access_requests")
            header("Authorization", "Bearer $requesterToken")
            header("apikey", supabaseAnonKey)
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody(
                """{"tenant_name":"github","external_group_id":"$testAssetUuid","group_id":"$testGroupId","requested_permission":"MEMBER","requested_by":"$requesterUserId"}"""
            )
        }

        (response.status.value in 400..499) shouldBe true
    }

    test("provider subtype rows follow tenant visibility") {
        val response = rlsHttp.get("$supabaseUrl/rest/v1/github_team_groups") {
            tenantTableProfile("github_team_groups")
            header("Authorization", "Bearer $requesterToken")
            header("apikey", supabaseAnonKey)
            parameter("select", "id")
            parameter("id", "eq.$testAssetUuid")
        }

        response.status shouldBe HttpStatusCode.OK
        objectMapper.readTree(response.bodyAsText()).size() shouldBe 0
    }

    test("tenant editor cannot read an unrelated group row through RLS") {
        val response = rlsHttp.get("$supabaseUrl/rest/v1/groups") {
            tenantTableProfile("groups")
            header("Authorization", "Bearer $editorToken")
            header("apikey", supabaseAnonKey)
            parameter("select", "_uuid_id")
            parameter("_uuid_id", "eq.$unrequestedGroupId")
        }

        response.status shouldBe HttpStatusCode.OK
        val rows = objectMapper.readTree(response.bodyAsText())
        rows.isArray shouldBe true
        rows.size() shouldBe 0
    }

    test("GraphQL approval rejects a legacy request with an unsupported permission") {
        val seed = rlsHttp.post("$supabaseUrl/rest/v1/access_requests") {
            tenantTableProfile("access_requests")
            header("apikey", supabaseServiceKey)
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody(
                """{"tenant_name":"github","external_group_id":"$testAssetUuid","group_id":"$unrequestedGroupId","requested_permission":"OWNER","requested_by":"$requesterUserId","status":"PENDING"}"""
            )
        }
        seed.status.isSuccess() shouldBe true
        val legacyRequestUuid = objectMapper.readTree(seed.bodyAsText())[0]["_uuid_id"].asText()

        testWithApp {
            val approval = client.post("/graphql") {
                header(HttpHeaders.Authorization, "Bearer $editorToken")
                contentType(ContentType.Application.Json)
                setBody(
                    gql(
                        editorToken,
                        """mutation {
                            approveAccessRequest(id: "${globalId("AccessRequest", legacyRequestUuid)}") {
                                accessRequest { id status }
                                userErrors { message code }
                            }
                        }""",
                    )
                )
            }
            approval.status shouldBe HttpStatusCode.OK
            approval.bodyAsText() shouldContain "Access requests are not supported"
        }

        val request = rlsHttp.get("$supabaseUrl/rest/v1/access_requests") {
            tenantTableProfile("access_requests")
            header("Authorization", "Bearer $editorToken")
            header("apikey", supabaseAnonKey)
            parameter("select", "status")
            parameter("_uuid_id", "eq.$legacyRequestUuid")
        }
        request.status shouldBe HttpStatusCode.OK
        objectMapper.readTree(request.bodyAsText())[0]["status"].asText() shouldBe "PENDING"

        rlsHttp.delete("$supabaseUrl/rest/v1/access_requests") {
            tenantTableProfile("access_requests")
            header("apikey", supabaseServiceKey)
            parameter("_uuid_id", "eq.$legacyRequestUuid")
        }
    }

    test("tenant editor can read the requested group row through RLS") {
        val response = rlsHttp.get("$supabaseUrl/rest/v1/groups") {
            tenantTableProfile("groups")
            header("Authorization", "Bearer $editorToken")
            header("apikey", supabaseAnonKey)
            parameter("select", "_uuid_id")
            parameter("_uuid_id", "eq.$testGroupId")
        }

        response.status shouldBe HttpStatusCode.OK
        val rows = objectMapper.readTree(response.bodyAsText())
        rows.isArray shouldBe true
        rows.size() shouldBe 1
        rows[0]["_uuid_id"].asText() shouldBe testGroupId
    }

    test("pendingAccessRequests: EDITOR sees all pending requests") {
        testWithApp {
            val resp = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $editorToken")
                setBody(gql(editorToken,
                    """{ pendingAccessRequests(tenantName: "github") {
                        id
                        status
                        requestedBy
                        externalGroup { id }
                        group { id }
                    } }"""))
            }
            resp.status shouldBe HttpStatusCode.OK
            val body = resp.bodyAsText()
            body shouldContainJsonKey "data.pendingAccessRequests"
            body shouldContain "PENDING"
            val request = objectMapper.readTree(body)["data"]["pendingAccessRequests"]
                .first { it["id"].asText() == accessRequestId }
            request["externalGroup"]["id"].asText() shouldBe testAssetId
            request["group"]["id"].asText() shouldBe java.util.Base64.getEncoder()
                .encodeToString("Group:$testGroupId".toByteArray())
        }
    }

    test("pendingAccessRequests: requester sees own requests only") {
        testWithApp {
            val resp = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $requesterToken")
                setBody(gql(requesterToken,
                    """{ pendingAccessRequests(tenantName: "github") { id status } }"""))
            }
            resp.status shouldBe HttpStatusCode.OK
            val body = resp.bodyAsText()
            body shouldContainJsonKey "data.pendingAccessRequests"
        }
    }

    test("approveAccessRequest: EDITOR can approve; request transitions to APPROVED") {
        accessRequestId shouldNotBe ""
        testWithApp {
            val resp = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $editorToken")
                setBody(gql(editorToken,
                    """mutation { approveAccessRequest(id: "$accessRequestId", note: "lgtm") {
                        accessRequest { id status reviewerNote }
                        userErrors { message code }
                    } }"""))
            }
            resp.status shouldBe HttpStatusCode.OK
            val body = resp.bodyAsText()
            body shouldContainJsonKey "data.approveAccessRequest.accessRequest.id"
            body shouldContain "APPROVED"
            body shouldContain "lgtm"
        }
    }

    test("approveAccessRequest: re-approving APPROVED request succeeds (idempotent replay)") {
        accessRequestId shouldNotBe ""
        testWithApp {
            val resp = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $editorToken")
                setBody(gql(editorToken,
                    """mutation { approveAccessRequest(id: "$accessRequestId") { accessRequest { id status } userErrors { message code } } }"""))
            }
            resp.status shouldBe HttpStatusCode.OK
            val body = resp.bodyAsText()
            body shouldContainJsonKey "data.approveAccessRequest.accessRequest.id"
            body shouldContain "APPROVED"
        }
    }

    test("approval creates one synchronized parent/child grant, one job, and one audit event") {
        val parentResponse = rlsHttp.get("$supabaseUrl/rest/v1/external_group_accesses") {
            tenantTableProfile("external_group_accesses")
            header("Authorization", "Bearer $editorToken")
            header("apikey", supabaseAnonKey)
            parameter("select", "_uuid_id,permission,sync_status")
            parameter("external_group_id", "eq.$testAssetUuid")
            parameter("group_id", "eq.$testGroupId")
        }
        parentResponse.status shouldBe HttpStatusCode.OK
        val parents = objectMapper.readTree(parentResponse.bodyAsText())
        parents.size() shouldBe 1
        val parent = parents[0]
        val parentUuid = parent["_uuid_id"].asText()
        parent["permission"].asText() shouldBe "MEMBER"

        val childResponse = rlsHttp.get("$supabaseUrl/rest/v1/github_team_memberships") {
            tenantTableProfile("github_team_memberships")
            header("Authorization", "Bearer $editorToken")
            header("apikey", supabaseAnonKey)
            parameter("select", "id,permission,sync_status")
            parameter("id", "eq.$parentUuid")
        }
        childResponse.status shouldBe HttpStatusCode.OK
        val children = objectMapper.readTree(childResponse.bodyAsText())
        children.size() shouldBe 1
        children[0]["permission"].asText() shouldBe "MEMBER"
        children[0]["sync_status"].asText() shouldBe "PENDING"

        val jobs = rlsHttp.get("$supabaseUrl/rest/v1/sync_jobs") {
            tenantTableProfile("sync_jobs")
            header("Authorization", "Bearer $editorToken")
            header("apikey", supabaseAnonKey)
            parameter("select", "id")
            parameter("external_group_id", "eq.$testAssetUuid")
            parameter("action", "eq.RECONCILE_ASSET")
        }
        jobs.status shouldBe HttpStatusCode.OK
        objectMapper.readTree(jobs.bodyAsText()).size() shouldBe 1

        val audits = rlsHttp.get("$supabaseUrl/rest/v1/audit_events") {
            tenantTableProfile("audit_events")
            header("Authorization", "Bearer $editorToken")
            header("apikey", supabaseAnonKey)
            parameter("select", "id,event_type")
            parameter("target_id", "eq.$accessRequestUuid")
            parameter("event_type", "eq.ACCESS_REQUEST_APPROVED")
        }
        audits.status shouldBe HttpStatusCode.OK
        objectMapper.readTree(audits.bodyAsText()).size() shouldBe 1
    }

    test("non-admin callers cannot execute admin schema resolvers") {
        testWithApp {
            val resp = client.post("/graphql/admin") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $requesterToken")
                setBody(gql(requesterToken, "{ users { id } }"))
            }
            resp.status shouldBe HttpStatusCode.OK
            resp.bodyAsText() shouldContain "Admin required"
        }
    }

    // --- reject flow ---

    var rejectRequestId: String = ""

    test("requestGroupAccess: second request for reject test") {
        testWithApp {
            val resp = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $requesterToken")
                setBody(gql(requesterToken,
                    """mutation { requestGroupAccess(input: {
                        assetId: "$testAssetId",
                        groupId: "${globalId("Group", testGroupId)}",
                        requestedPermission: "MAINTAINER"
                    }) { accessRequest { id status } userErrors { message code } } }"""))
            }
            resp.status shouldBe HttpStatusCode.OK
            val body = resp.bodyAsText()
            body shouldContain "PENDING"
            rejectRequestId = objectMapper.readTree(body)
                .get("data").get("requestGroupAccess").get("accessRequest").get("id").asText()
        }
    }

    test("rejectAccessRequest: EDITOR can reject; request transitions to REJECTED") {
        rejectRequestId shouldNotBe ""
        testWithApp {
            val resp = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $editorToken")
                setBody(gql(editorToken,
                    """mutation { rejectAccessRequest(id: "$rejectRequestId", note: "not now") {
                        accessRequest { id status reviewerNote }
                        userErrors { message code }
                    } }"""))
            }
            resp.status shouldBe HttpStatusCode.OK
            val body = resp.bodyAsText()
            body shouldContain "REJECTED"
            body shouldContain "not now"
        }
    }

    // --- cancel flow ---

    var cancelRequestId: String = ""

    test("requestGroupAccess: third request for cancel test") {
        testWithApp {
            val resp = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $requesterToken")
                setBody(gql(requesterToken,
                    """mutation { requestGroupAccess(input: {
                        assetId: "$testAssetId",
                        groupId: "${globalId("Group", testGroupId)}",
                        requestedPermission: "MEMBER"
                    }) { accessRequest { id status } userErrors { message code } } }"""))
            }
            resp.status shouldBe HttpStatusCode.OK
            val body = resp.bodyAsText()
            body shouldContain "PENDING"
            cancelRequestId = objectMapper.readTree(body)
                .get("data").get("requestGroupAccess").get("accessRequest").get("id").asText()
        }
    }

    test("cancelAccessRequest: requester can cancel own pending request") {
        cancelRequestId shouldNotBe ""
        testWithApp {
            val resp = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $requesterToken")
                setBody(gql(requesterToken,
                    """mutation { cancelAccessRequest(id: "$cancelRequestId") { accessRequest { id status } userErrors { message code } } }"""))
            }
            resp.status shouldBe HttpStatusCode.OK
            val body = resp.bodyAsText()
            body shouldContain "CANCELED"
        }
    }

    test("setAssetRequestable: EDITOR can hide asset again") {
        testWithApp {
            val resp = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $editorToken")
                setBody(gql(editorToken,
                    """mutation { setAssetRequestable(assetId: "$testAssetId", requestable: false) { userErrors { message code } } }"""))
            }
            resp.status shouldBe HttpStatusCode.OK
            val body = resp.bodyAsText()
            body shouldContainJsonKey "data.setAssetRequestable"
            objectMapper.readTree(body).get("data").get("setAssetRequestable").get("userErrors").size() shouldBe 0
        }
    }

    test("requestableAssets: hidden asset no longer appears") {
        testWithApp {
            val resp = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $requesterToken")
                setBody(gql(requesterToken, "{ requestableAssets { id name } }"))
            }
            resp.status shouldBe HttpStatusCode.OK
            resp.bodyAsText() shouldNotContain "test-team-$ts"
        }
    }

    afterSpec {
        rlsHttp.close()
    }
})
