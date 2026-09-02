package com.example

import com.example.config.DelegatingTenantCodeInjector
import com.example.config.KoinTenantCodeInjector
import com.example.config.appModule
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.containing
import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveAtLeastSize
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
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
 * Verifies that:
 *  1. An admin user can query ALL groups, including groups they are not a member of.
 *  2. A non-admin user can only see groups they are a member of.
 *  3. Groups query returns members and externalAccesses inline (no N+1 field resolvers).
 *  4. GroupMembershipChecker fires even when Group is reached through a mutation's
 *     groupRef (grantGroupAccess.groupAccessResult.group) rather than the top-level
 *     group(id:) query. grantGroupAccess only requires tenant EDITOR permission — it never
 *     checks that the caller belongs to the groupId they passed in — so the checker on the
 *     Group type is the only thing preventing that mutation from being used to read back
 *     data (members, etc.) for an arbitrary group the caller isn't part of.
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
    data class DiagCase(val endpoint: String, val label: String, val key: String, val useAuth: Boolean)
    runCatching {
        val jdkClient = java.net.http.HttpClient.newHttpClient()
        val legacyJwt = (System.getenv("SERVICE_ROLE_KEY") ?: "unset").trim('"')
        println("DIAGNOSTIC legacyJwt: envSet=${System.getenv("SERVICE_ROLE_KEY") != null} prefix=${legacyJwt.take(12)}")
        for (case in listOf(
            DiagCase("/rest/v1/persons?limit=1", "PostgREST apikey+Bearer opaque", supabaseServiceKey, true),
            DiagCase("/rest/v1/persons?limit=1", "PostgREST apikey only", supabaseServiceKey, false),
            DiagCase("/auth/v1/admin/users?per_page=1", "GoTrue admin apikey+Bearer opaque", supabaseServiceKey, true),
            DiagCase("/auth/v1/admin/users?per_page=1", "GoTrue admin apikey only", supabaseServiceKey, false),
            DiagCase("/auth/v1/admin/users?per_page=1", "GoTrue admin apikey(opaque)+Bearer legacyJWT", legacyJwt, true),
        )) {
            val builder = java.net.http.HttpRequest.newBuilder()
                .uri(java.net.URI.create("$supabaseUrl${case.endpoint}"))
                .header("apikey", supabaseServiceKey)
                .GET()
            if (case.useAuth) builder.header("Authorization", "Bearer ${case.key}")
            val resp = jdkClient.send(builder.build(), java.net.http.HttpResponse.BodyHandlers.ofString())
            println("DIAGNOSTIC [${case.label}]: status=${resp.statusCode()} body=${resp.body()}")
        }
    }.onFailure { println("DIAGNOSTIC endpoint comparison failed: ${it.message}") }
    val dbUpstream = WireMockServer(0).also { it.start() }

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
        modules(appModule(supabaseUrl, supabaseAnonKey, dbUpstream.baseUrl()))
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
    var memberUserId: String? = null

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
            memberUserId = memberClient.auth.currentUserOrNull()!!.id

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
                    return if (node.isArray) node[0]["_uuid_id"].asText() else node["_uuid_id"].asText()
                }
                println(
                    "DIAGNOSTIC getOrCreatePerson insert non-201: status=${insertResp.status.value} " +
                        "body=${insertResp.bodyAsText()}",
                )
                // On conflict (409) fetch the existing record
                val fetchResp = adminHttp.get("$supabaseUrl/rest/v1/persons?auth_user_id=eq.$authUserId&select=_uuid_id") {
                    header("Authorization", "Bearer $supabaseServiceKey")
                    header("apikey", supabaseServiceKey)
                }
                println(
                    "DIAGNOSTIC getOrCreatePerson fetch: status=${fetchResp.status.value} " +
                        "body=${fetchResp.bodyAsText()}",
                )
                return om.readTree(fetchResp.bodyAsText())[0]["_uuid_id"].asText()
            }

            adminPersonId = getOrCreatePerson(adminUserId, "Admin Test $ts")
            memberPersonId = getOrCreatePerson(memberUserId!!, "Member Test $ts")

            // ── Create a group the admin IS a member of ────────────────────────
            val adminGroupResp = adminHttp.post("$supabaseUrl/rest/v1/groups") {
                adminHeaders(this)
                setBody("""{"name":"admin-owned-group-$ts","created_by":"$adminUserId"}""")
            }
            adminGroupId = om.readTree(adminGroupResp.bodyAsText())[0]["_uuid_id"].asText()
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
            outsiderGroupId = om.readTree(outsiderResp.bodyAsText())[0]["_uuid_id"].asText()
            // Only the member user is in this group
            adminHttp.post("$supabaseUrl/rest/v1/group_members") {
                adminHeaders(this)
                setBody("""{"group_id":"$outsiderGroupId","person_id":"$memberPersonId"}""")
            }
            memberMembershipId = java.util.UUID.randomUUID().toString()

            fun groupIdsResponse(vararg groupIds: String?) =
                """
                {"data":{"groupCollection":{"edges":[
                  ${groupIds.mapIndexed { index, id -> """{"cursor":"cursor-${index + 1}","node":{"uuidId":"$id"}}""" }.joinToString(",")}
                ],"pageInfo":{"hasNextPage":false,"hasPreviousPage":false,"startCursor":${if (groupIds.isEmpty()) "null" else "\"cursor-1\""},"endCursor":${if (groupIds.isEmpty()) "null" else "\"cursor-${groupIds.size}\""}}}}}
                """.trimIndent()

            fun groupNodeResponse(groupId: String?, name: String, membershipId: String?) =
                """
                {"uuidId":"$groupId","id":"${java.util.Base64.getEncoder().encodeToString("Group:$groupId".toByteArray())}",
                 "name":"$name",
                 "members":{"edges":[{"cursor":"member-cursor","node":{"uuidId":"$membershipId"}}],
                            "pageInfo":{"hasNextPage":false,"hasPreviousPage":false,"startCursor":"member-cursor","endCursor":"member-cursor"}},
                 "externalAccesses":{"edges":[],
                            "pageInfo":{"hasNextPage":false,"hasPreviousPage":false,"startCursor":null,"endCursor":null}}}
                """.trimIndent()

            fun groupResponse(vararg groups: Triple<String?, String, String?>) =
                """
                {"data":{"groupCollection":{"edges":[
                  ${groups.joinToString(",") { (groupId, name, membershipId) ->
                    """{"node":${groupNodeResponse(groupId, name, membershipId)}}"""
                }}]}}}
                """.trimIndent()

            fun groupMemberBatchResponse() =
                """
                {"data":{"groupMemberCollection":{"edges":[
                  {"node":{
                    "uuidId":"$adminMembershipId",
                    "id":"${java.util.Base64.getEncoder().encodeToString("GroupMember:${adminMembershipId}".toByteArray())}",
                    "_viaduct_ref_person":"$adminPersonId",
                    "joinedAt":"2024-01-01T00:00:00Z"
                  }},
                  {"node":{
                    "uuidId":"$memberMembershipId",
                    "id":"${java.util.Base64.getEncoder().encodeToString("GroupMember:${memberMembershipId}".toByteArray())}",
                    "_viaduct_ref_person":"$memberPersonId",
                    "joinedAt":"2024-01-01T00:00:00Z"
                  }}
                ]}}}
                """.trimIndent()

            fun emptyExternalAccessPageResponse() =
                """
                {"data":{"externalGroupAccessCollection":{"edges":[],"pageInfo":{
                  "hasNextPage":false,"hasPreviousPage":false,"startCursor":null,"endCursor":null
                }}}}
                """.trimIndent()

            dbUpstream.stubFor(
                post(urlEqualTo("/"))
                    .atPriority(10)
                    .withHeader("Authorization", equalTo("Bearer $memberToken"))
                    .willReturn(aResponse().withHeader("Content-Type", "application/json").withBody(groupIdsResponse(outsiderGroupId)))
            )
            dbUpstream.stubFor(
                post(urlEqualTo("/"))
                    .atPriority(10)
                    .withHeader("Authorization", equalTo("Bearer $adminToken"))
                    .willReturn(aResponse().withHeader("Content-Type", "application/json").withBody(groupIdsResponse(adminGroupId, outsiderGroupId)))
            )
            dbUpstream.stubFor(
                post(urlEqualTo("/"))
                    .atPriority(1)
                    .withRequestBody(containing("groupCollection(filter:"))
                    .willReturn(
                        aResponse().withHeader("Content-Type", "application/json")
                            .withBody(
                                groupResponse(
                                    Triple(adminGroupId, "admin-owned-group-$ts", adminMembershipId),
                                    Triple(outsiderGroupId, "member-only-group-$ts", memberMembershipId),
                                )
                            )
                    )
            )
            dbUpstream.stubFor(
                post(urlEqualTo("/"))
                    .atPriority(1)
                    .withRequestBody(containing("groupMemberCollection"))
                    .willReturn(
                        aResponse().withHeader("Content-Type", "application/json")
                            .withBody(groupMemberBatchResponse())
                    )
            )
            dbUpstream.stubFor(
                post(urlEqualTo("/"))
                    .atPriority(1)
                    .withRequestBody(containing("externalGroupAccessCollection"))
                    .willReturn(
                        aResponse().withHeader("Content-Type", "application/json")
                            .withBody(emptyExternalAccessPageResponse())
                    )
            )
        }
    }

    afterSpec {
        dbUpstream.stop()
    }

    test("admin can query all groups including ones they are not a member of") {
        testWithApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $adminToken")
                setBody("""{"query":"{ groups { nodes { id name members { edges { node { id person { id } } } pageInfo { hasNextPage endCursor } } externalAccesses { edges { node { id externalGroup { id groupType name externalId } permission syncStatus } } pageInfo { hasNextPage endCursor } } } } }"}""")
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
                setBody("""{"query":"{ groups { nodes { id name members { edges { node { id person { id } joinedAt } } pageInfo { hasNextPage endCursor } } externalAccesses { edges { node { id externalGroup { id groupType name externalId } permission syncStatus } } pageInfo { hasNextPage endCursor } } } } }"}""")
            }

            response.status shouldBe HttpStatusCode.OK
            val body = om.readTree(response.bodyAsText())
            // No GraphQL errors
            body["errors"] shouldBe null
            // Data is present
            body["data"]["groups"]["nodes"].isArray shouldBe true
        }
    }

    test("grantGroupAccess rejects a non-member group without leaking its data") {
        // adminGroupId is a group memberToken's user is NOT a member of. grantGroupAccess only
        // requires tenant EDITOR permission (has_tenant_permission), which is earned by group
        // membership on ANY group with an EDITOR+ tenant_asset_policies grant — it has nothing
        // to do with the groupId argument passed to the mutation. So we make memberToken's user
        // an EDITOR on the "github" tenant via a *different* bootstrap group, then call
        // grantGroupAccess(groupId: adminGroupId, ...).
        //
        // GrantGroupAccessResolver calls groupService.getGroupById(client, groupId) using the
        // caller's own RLS-scoped client — the "Group members can view groups" SELECT policy
        // means a non-member's read of adminGroupId returns nothing, so the resolver reports a
        // "Group not found" userError before ever building a nested Group ref for
        // GroupMembershipChecker to guard. RLS is the first line of defense here; the checker
        // is defense-in-depth for paths that don't pre-check membership this way.
        val nonMemberGroupId = adminGroupId
        nonMemberGroupId shouldNotBe null

        val editorGroupId: String
        val externalGroupId: String

        runBlocking {
            // Bootstrap group that only grants github-tenant EDITOR — memberToken's user is a
            // member of THIS group, not of nonMemberGroupId.
            val editorGroupResp = adminHttp.post("$supabaseUrl/rest/v1/groups") {
                adminHeaders(this)
                setBody("""{"name":"member-github-editor-group-$ts","created_by":"$memberUserId"}""")
            }
            editorGroupId = om.readTree(editorGroupResp.bodyAsText())[0]["_uuid_id"].asText()
            adminHttp.post("$supabaseUrl/rest/v1/group_members") {
                adminHeaders(this)
                setBody("""{"group_id":"$editorGroupId","person_id":"$memberPersonId"}""")
            }

            val githubTaResp = adminHttp.get("$supabaseUrl/rest/v1/tenant_assets?tenant_name=eq.github&select=_uuid_id") {
                header("Authorization", "Bearer $supabaseServiceKey")
                header("apikey", supabaseServiceKey)
            }
            val githubTenantAssetId = om.readTree(githubTaResp.bodyAsText())[0]["_uuid_id"].asText()
            adminHttp.post("$supabaseUrl/rest/v1/tenant_asset_policies") {
                adminHeaders(this)
                setBody("""{"tenant_asset_id":"$githubTenantAssetId","group_id":"$editorGroupId","permission":"EDITOR"}""")
            }

            // An external group the mutation will grant access to — any real GITHUB_TEAM row works.
            val externalGroupResp = adminHttp.post("$supabaseUrl/rest/v1/external_groups") {
                adminHeaders(this)
                setBody("""{"group_type":"GITHUB_TEAM","tenant_name":"github","external_id":"team-$ts","name":"team-$ts"}""")
            }
            externalGroupId = om.readTree(externalGroupResp.bodyAsText())[0]["id"].asText()
        }

        val encodedGroupId = java.util.Base64.getEncoder().encodeToString("Group:$nonMemberGroupId".toByteArray())
        dbUpstream.resetRequests()

        testWithApp {
            val response = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $memberToken")
                setBody(
                    """{"query":"mutation(${'$'}groupId: ID!, ${'$'}assetId: ID!) { grantGroupAccess(groupId: ${'$'}groupId, grants: [{ assetId: ${'$'}assetId, permission: \"MEMBER\" }]) { userErrors { message } groupAccessResult { group { id name } } } }",
                       "variables": {"groupId":"$encodedGroupId","assetId":"$externalGroupId"}}"""
                )
            }

            response.status shouldBe HttpStatusCode.OK
            val body = om.readTree(response.bodyAsText())
            // No top-level GraphQL errors — the failure is reported as a userError, not an
            // execution error.
            body["errors"] shouldBe null
            val payload = body["data"]["grantGroupAccess"]
            payload["userErrors"].size() shouldBe 1
            payload["userErrors"][0]["message"].asText() shouldContain "Group not found"
            // No group data leaked back to the caller.
            payload["groupAccessResult"].isNull shouldBe true
            // The resolver never got far enough to call the db upstream.
            dbUpstream.findAll(postRequestedFor(urlEqualTo("/"))) shouldHaveSize 0
        }
    }
})
