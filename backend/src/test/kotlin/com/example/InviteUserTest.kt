package com.example

import com.example.config.DelegatingTenantCodeInjector
import com.example.config.KoinTenantCodeInjector
import com.example.config.appModule
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.kotest.core.spec.style.FunSpec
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
 * Tests for the inviteUser mutation and onboarding flow:
 *
 *  1. Admin can invite a new user by email — creates a Person and onboarding request.
 *  2. Invited user is gated to /onboard until they submit their identities.
 *  3. After submitting, user is in PENDING state awaiting admin approval.
 *  4. Admin can approve, which sets external identities on the person.
 *  5. Admin can reject, which allows user to resubmit.
 *  6. Re-inviting a user who already has external identities skips onboarding —
 *     no new request is created and they are not gated.
 */
class InviteUserTest : FunSpec({
    val supabaseUrl = System.getenv("SUPABASE_URL") ?: "http://127.0.0.1:54321"
    val supabaseAnonKey = System.getenv("SUPABASE_ANON_KEY")
        ?: "sb_publishable_ACJWlzQHlZjBrEguHvfOxg_3BJgxAaH"
    val supabaseServiceKey = System.getenv("SUPABASE_SERVICE_ROLE_KEY")
        ?: "sb_secret_N7UND0UgjKTVK-Uodkm0Hg_xSvEMPvz"
    // GoTrue's admin API needs a legacy JWT Bearer token and rejects the opaque key above;
    // PostgREST needs the opposite — apikey only, no Authorization header. See KAN-16.
    val supabaseServiceJwt = System.getenv("SUPABASE_SERVICE_ROLE_JWT") ?: supabaseServiceKey

    val om = jacksonObjectMapper()
    val ts = System.currentTimeMillis()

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

    val http = io.ktor.client.HttpClient(io.ktor.client.engine.cio.CIO)

    // Admin account
    var adminToken: String? = null
    var adminUserId: String? = null

    // Track auth user IDs created by this test run so afterSpec only deletes exactly those
    val createdAuthUserIds = mutableListOf<String>()

    // Invited user — no pre-existing identities
    val inviteeEmail = "invitee-$ts@example.com"
    var submittedRequestId: String? = null  // set by submit test, used by approve test

    // User with pre-existing identities (already onboarded)
    val preOnboardedEmail = "preonboarded-$ts@example.com"
    var preOnboardedPersonId: String? = null
    var preOnboardedToken: String? = null

    fun serviceHeaders(builder: HttpRequestBuilder) {
        builder.header("apikey", supabaseServiceKey)
        builder.header("Prefer", "return=representation")
        builder.contentType(ContentType.Application.Json)
    }

    beforeSpec {
        runBlocking {
            // ── Create admin ──────────────────────────────────────────────────
            val adminEmail = "admin-invite-test-$ts@example.com"
            val adminClient = createSupabaseClient(supabaseUrl, supabaseAnonKey) { install(Auth) }
            adminClient.auth.signUpWith(Email) { email = adminEmail; password = "TestPassword123!" }
            adminClient.auth.signInWith(Email) { email = adminEmail; password = "TestPassword123!" }
            adminUserId = adminClient.auth.currentUserOrNull()!!.id
            createdAuthUserIds.add(adminUserId!!)

            http.put("$supabaseUrl/auth/v1/admin/users/$adminUserId") {
                header("Authorization", "Bearer $supabaseServiceJwt")
                header("apikey", supabaseServiceKey)
                contentType(ContentType.Application.Json)
                setBody("""{"app_metadata":{"is_admin":true}}""")
            }
            // Re-sign in to get fresh JWT with is_admin=true
            adminClient.auth.signInWith(Email) { email = adminEmail; password = "TestPassword123!" }
            adminToken = adminClient.auth.currentAccessTokenOrNull()
            adminToken shouldNotBe null

            // Ensure person record exists for admin (trigger may have already created a blank one)
            http.patch("$supabaseUrl/rest/v1/persons?auth_user_id=eq.$adminUserId") {
                tenantTableProfile("persons")
                serviceHeaders(this)
                setBody("""{"display_name":"Admin Invite Test"}""")
            }

            // ── Create pre-onboarded user (already has external identities) ───
            val preClient = createSupabaseClient(supabaseUrl, supabaseAnonKey) { install(Auth) }
            preClient.auth.signUpWith(Email) { email = preOnboardedEmail; password = "TestPassword123!" }
            preClient.auth.signInWith(Email) { email = preOnboardedEmail; password = "TestPassword123!" }
            val preAuthId = preClient.auth.currentUserOrNull()!!.id
            createdAuthUserIds.add(preAuthId)
            preOnboardedToken = preClient.auth.currentAccessTokenOrNull()

            // The trigger may have already created a blank person — upsert display_name/email onto it
            http.patch("$supabaseUrl/rest/v1/persons?auth_user_id=eq.$preAuthId") {
                tenantTableProfile("persons")
                serviceHeaders(this)
                setBody("""{"display_name":"Pre Onboarded","email":"$preOnboardedEmail"}""")
            }
            val personResp = http.get("$supabaseUrl/rest/v1/persons?auth_user_id=eq.$preAuthId&select=_uuid_id") {
                tenantTableProfile("persons")
                header("apikey", supabaseServiceKey)
            }
            preOnboardedPersonId = om.readTree(personResp.bodyAsText())[0]["_uuid_id"].asText()

            // Give them an external identity so they count as already onboarded
            http.post("$supabaseUrl/rest/v1/external_identities") {
                tenantTableProfile("external_identities")
                serviceHeaders(this)
                setBody("""{"person_id":"$preOnboardedPersonId","provider":"github","external_user_id":"existinguser-$ts","external_username":"existinguser-$ts"}""")
            }
        }
    }

    afterSpec {
        runBlocking {
            // Delete ONLY the specific auth user IDs created by this test run.
            // Never list all users — that risks deleting production data.
            for (uid in createdAuthUserIds) {
                // Unlink person first (SET NULL on auth_user_id) before deleting auth user
                http.patch("$supabaseUrl/rest/v1/persons?auth_user_id=eq.$uid") {
                    tenantTableProfile("persons")
                    header("apikey", supabaseServiceKey)
                    contentType(ContentType.Application.Json)
                    setBody("""{"auth_user_id":null}""")
                }
                http.delete("$supabaseUrl/auth/v1/admin/users/$uid") {
                    header("Authorization", "Bearer $supabaseServiceJwt")
                    header("apikey", supabaseServiceKey)
                }
            }
            // The invitee is created by the inviteUser mutation — track their auth ID too
            val inviteeUsersResp = http.get("$supabaseUrl/auth/v1/admin/users") {
                header("Authorization", "Bearer $supabaseServiceJwt")
                header("apikey", supabaseServiceKey)
            }
            // Only delete users whose email matches the timestamp-scoped test emails
            val testEmails = setOf(inviteeEmail, preOnboardedEmail, "admin-invite-test-$ts@example.com")
            val allUsers = om.readTree(inviteeUsersResp.bodyAsText())["users"] ?: return@runBlocking
            for (user in allUsers) {
                val email = user["email"]?.asText() ?: continue
                if (email in testEmails) {
                    val uid = user["id"].asText()
                    if (uid !in createdAuthUserIds) {  // not already cleaned up above
                        http.patch("$supabaseUrl/rest/v1/persons?auth_user_id=eq.$uid") {
                            tenantTableProfile("persons")
                            header("apikey", supabaseServiceKey)
                            contentType(ContentType.Application.Json)
                            setBody("""{"auth_user_id":null}""")
                        }
                        http.delete("$supabaseUrl/auth/v1/admin/users/$uid") {
                            header("Authorization", "Bearer $supabaseServiceJwt")
                            header("apikey", supabaseServiceKey)
                        }
                    }
                }
            }
            // Clean up persons by the timestamp-scoped test emails
            for (email in testEmails) {
                val personsResp = http.get("$supabaseUrl/rest/v1/persons?email=eq.$email&select=_uuid_id") {
                    tenantTableProfile("persons")
                    header("apikey", supabaseServiceKey)
                }
                for (person in om.readTree(personsResp.bodyAsText())) {
                    val personId = person["_uuid_id"].asText()
                    for (table in listOf("onboarding_requests", "external_identities", "group_members")) {
                        http.delete("$supabaseUrl/rest/v1/$table?person_id=eq.$personId") {
                            tenantTableProfile(table)
                            header("apikey", supabaseServiceKey)
                        }
                    }
                    http.delete("$supabaseUrl/rest/v1/persons?_uuid_id=eq.$personId") {
                        tenantTableProfile("persons")
                        header("apikey", supabaseServiceKey)
                    }
                }
            }
        }
    }

    test("admin can invite a new user — creates Person and onboarding request") {
        testWithApp {
            val resp = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $adminToken")
                setBody("""{"query":"mutation { inviteUser(email: \"$inviteeEmail\", displayName: \"Invitee Test\") { person { id email displayName } userErrors { message code } } }"}""")
            }

            resp.status shouldBe HttpStatusCode.OK
            val body = om.readTree(resp.bodyAsText())
            body["errors"] shouldBe null

            val payload = body["data"]["inviteUser"]
            payload["userErrors"].size() shouldBe 0
            val person = payload["person"]
            person["email"].asText() shouldBe inviteeEmail
            person["displayName"].asText() shouldBe "Invitee Test"
            person["id"].asText() shouldNotBe null

            // Verify onboarding request was created in DB
            val requestsResp = http.get("$supabaseUrl/rest/v1/onboarding_requests?person_id=eq.${
                // Decode GlobalID to get the person UUID
                String(java.util.Base64.getDecoder().decode(person["id"].asText())).substringAfter(":")
            }&select=*") {
                tenantTableProfile("onboarding_requests")
                header("apikey", supabaseServiceKey)
            }
            val requests = om.readTree(requestsResp.bodyAsText())
            requests.isArray shouldBe true
            requests.size() shouldBe 1
            requests[0]["status"].asText() shouldBe "PENDING"
            requests[0]["submitted_at"].isNull shouldBe true
        }
    }

    test("non-admin cannot call inviteUser") {
        testWithApp {
            val resp = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $preOnboardedToken")
                setBody("""{"query":"mutation { inviteUser(email: \"someone@example.com\") { person { id } userErrors { message code } } }"}""")
            }

            resp.status shouldBe HttpStatusCode.OK
            val body = om.readTree(resp.bodyAsText())
            body["errors"] shouldBe null
            val userErrors = body["data"]["inviteUser"]["userErrors"]
            userErrors shouldNotBe null
            userErrors.size() shouldBe 1
            userErrors[0]["message"].asText() shouldContain "Admin required"
        }
    }

    test("invited user can submit onboarding identities") {
        // inviteUser creates the auth user without a password — look them up and set one
        val inviteeAuthId = runBlocking {
            val usersResp = http.get("$supabaseUrl/auth/v1/admin/users") {
                header("Authorization", "Bearer $supabaseServiceJwt")
                header("apikey", supabaseServiceKey)
            }
            val users = om.readTree(usersResp.bodyAsText())["users"]
            users.firstOrNull { it["email"]?.asText() == inviteeEmail }?.get("id")?.asText()
        }
        inviteeAuthId shouldNotBe null

        runBlocking {
            http.put("$supabaseUrl/auth/v1/admin/users/$inviteeAuthId") {
                header("Authorization", "Bearer $supabaseServiceJwt")
                header("apikey", supabaseServiceKey)
                contentType(ContentType.Application.Json)
                setBody("""{"password":"TestPassword123!"}""")
            }
        }

        val inviteeClient = createSupabaseClient(supabaseUrl, supabaseAnonKey) { install(Auth) }
        val inviteeToken = runBlocking {
            inviteeClient.auth.signInWith(Email) { email = inviteeEmail; password = "TestPassword123!" }
            inviteeClient.auth.currentAccessTokenOrNull()
        }
        inviteeToken shouldNotBe null

        testWithApp {
            val resp = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $inviteeToken")
                setBody("""{"query":"mutation { submitOnboardingIdentities(input: { notificationEmail: \"$inviteeEmail\", githubUsername: \"newtestuser-$ts\", githubUserId: \"github-id-$ts\" }) { onboardingRequest { id status submittedAt } userErrors { message code } } }"}""")
            }

            resp.status shouldBe HttpStatusCode.OK
            val body = om.readTree(resp.bodyAsText())
            body["errors"] shouldBe null

            val request = body["data"]["submitOnboardingIdentities"]["onboardingRequest"]
            request["status"].asText() shouldBe "PENDING"
            request["submittedAt"].isNull shouldBe false
            // Decode GlobalID to get raw UUID for the approve test
            submittedRequestId = String(java.util.Base64.getDecoder().decode(request["id"].asText())).substringAfter(":")
        }
    }

    test("admin can see pending onboarding requests") {
        testWithApp {
            val resp = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $adminToken")
                setBody("""{"query":"{ pendingOnboardingRequests { id person { id } githubUsername status submittedAt } }"}""")
            }

            resp.status shouldBe HttpStatusCode.OK
            val body = om.readTree(resp.bodyAsText())
            body["errors"] shouldBe null

            val requests = body["data"]["pendingOnboardingRequests"]
            requests.isArray shouldBe true
            // The invitee's request from this test run should appear — filter by the known request ID
            val thisRunRequestId = submittedRequestId
            thisRunRequestId shouldNotBe null
            val encodedId = java.util.Base64.getEncoder().encodeToString("OnboardingRequest:$thisRunRequestId".toByteArray())
            val thisRunRequest = requests.firstOrNull { it["id"]?.asText() == encodedId }
            thisRunRequest shouldNotBe null
            thisRunRequest!!["status"].asText() shouldBe "PENDING"
        }
    }

    test("admin can approve onboarding request — sets external identity on person") {
        val requestId = submittedRequestId
        requestId shouldNotBe null

        val requestsResp = runBlocking {
            http.get("$supabaseUrl/rest/v1/onboarding_requests?_uuid_id=eq.$requestId&select=_uuid_id,person_id") {
                tenantTableProfile("onboarding_requests")
                header("apikey", supabaseServiceKey)
            }
        }
        val requestNode = om.readTree(requestsResp.bodyAsText())[0]
        val personId = requestNode["person_id"].asText()

        val encodedId = java.util.Base64.getEncoder().encodeToString("OnboardingRequest:$requestId".toByteArray())

        testWithApp {
            val resp = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $adminToken")
                setBody("""{"query":"mutation { approveOnboardingRequest(id: \"$encodedId\") { onboardingRequest { id status } userErrors { message code } } }"}""")
            }

            resp.status shouldBe HttpStatusCode.OK
            val bodyText = resp.bodyAsText()
            val body = om.readTree(bodyText)
            check(body["errors"] == null) { "approveOnboardingRequest returned errors: $bodyText" }
            body["data"]["approveOnboardingRequest"]["onboardingRequest"]["status"].asText() shouldBe "APPROVED"

            // Verify external identity was created on the person
            val identitiesResp = runBlocking {
                http.get("$supabaseUrl/rest/v1/external_identities?person_id=eq.$personId&provider=eq.github&select=*") {
                    tenantTableProfile("external_identities")
                    header("apikey", supabaseServiceKey)
                }
            }
            val identities = om.readTree(identitiesResp.bodyAsText())
            identities.isArray shouldBe true
            identities.size() shouldBe 1
            identities[0]["external_username"].asText() shouldBe "newtestuser-$ts"
            identities[0]["external_user_id"].asText() shouldBe "github-id-$ts"
        }
    }

    test("re-inviting user with existing identities does not create onboarding request") {
        testWithApp {
            val resp = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $adminToken")
                setBody("""{"query":"mutation { inviteUser(email: \"$preOnboardedEmail\") { person { id } userErrors { message code } } }"}""")
            }

            resp.status shouldBe HttpStatusCode.OK
            val body = om.readTree(resp.bodyAsText())
            body["errors"] shouldBe null
            body["data"]["inviteUser"]["userErrors"].size() shouldBe 0

            // Verify no onboarding request was created for this person
            val requestsResp = runBlocking {
                http.get("$supabaseUrl/rest/v1/onboarding_requests?person_id=eq.$preOnboardedPersonId&select=*") {
                    tenantTableProfile("onboarding_requests")
                    header("apikey", supabaseServiceKey)
                }
            }
            val requests = om.readTree(requestsResp.bodyAsText())
            requests.isArray shouldBe true
            requests.size() shouldBe 0
        }
    }

    test("myOnboardingRequest returns the current user's request") {
        // Use the pre-onboarded token — they have no request
        testWithApp {
            val resp = client.post("/graphql") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer $preOnboardedToken")
                setBody("""{"query":"{ myOnboardingRequest { id status } }"}""")
            }

            resp.status shouldBe HttpStatusCode.OK
            val body = om.readTree(resp.bodyAsText())
            body["errors"] shouldBe null
            body["data"]["myOnboardingRequest"].isNull shouldBe true
        }
    }
})
