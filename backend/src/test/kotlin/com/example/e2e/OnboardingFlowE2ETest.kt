package com.example.e2e

import com.example.databaseDelete
import com.example.databaseGet
import com.example.databasePatch
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.microsoft.playwright.Browser
import com.microsoft.playwright.BrowserContext
import com.microsoft.playwright.Page
import com.microsoft.playwright.Playwright
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.runBlocking

/**
 * End-to-end test for the self-signup onboarding flow.
 *
 * Requires the backend and frontend to be running. Configure via environment variables:
 *   E2E_APP_URL     — browser-facing app URL (default: http://localhost:5173)
 *   E2E_API_URL     — GraphQL API URL for test calls, direct to backend (default: http://localhost:10000/graphql)
 *   SUPABASE_URL    — Supabase URL (default: http://127.0.0.1:54321)
 *
 * Run with: ./gradlew e2eTest
 *
 * Tests use timestamped data and clean up in afterSpec — safe to run against the
 * shared dev Supabase instance without interfering with real data.
 */
class OnboardingFlowE2ETest : FunSpec({
    // Only run when explicitly invoked via `./gradlew e2eTest` (sets -De2e.tests.enabled=true)
    val e2eEnabled = System.getProperty("e2e.tests.enabled") == "true"

    val supabaseUrl = System.getenv("SUPABASE_URL") ?: "http://127.0.0.1:54321"
    val supabaseAnonKey = System.getenv("SUPABASE_ANON_KEY")
        ?: "sb_publishable_ACJWlzQHlZjBrEguHvfOxg_3BJgxAaH"
    val supabaseServiceKey = System.getenv("SUPABASE_SERVICE_ROLE_KEY")
        ?: "sb_secret_N7UND0UgjKTVK-Uodkm0Hg_xSvEMPvz"
    // GoTrue's admin API needs a legacy JWT Bearer token and rejects the opaque key above;
    // pg_graphql needs the opposite — apikey only, no Authorization header. See KAN-16.
    val supabaseServiceJwt = System.getenv("SUPABASE_SERVICE_ROLE_JWT") ?: supabaseServiceKey
    val appUrl = System.getenv("E2E_APP_URL") ?: "http://localhost:5173"
    // API calls from the test JVM go direct to the backend (bypasses ngrok rate limiting)
    val apiUrl = System.getenv("E2E_API_URL") ?: "http://localhost:10000/graphql"

    val om = jacksonObjectMapper()
    val http = HttpClient(CIO)
    val ts = System.currentTimeMillis()

    val adminEmail = "admin-e2e-$ts@example.com"
    val newUserEmail = "newuser-e2e-$ts@example.com"
    val testPassword = "TestPassword123!"

    lateinit var playwright: Playwright
    lateinit var browser: Browser
    var adminToken: String? = null
    var adminUserId: String? = null
    var adminPersonId: String? = null
    var newUserAuthId: String? = null
    var newUserPersonId: String? = null

    // For GoTrue admin endpoints (/auth/v1/admin/*), which require a legacy JWT Bearer token.
    fun goTrueHeaders(builder: HttpRequestBuilder) {
        builder.header("Authorization", "Bearer $supabaseServiceJwt")
        builder.header("apikey", supabaseServiceKey)
        builder.header("Prefer", "return=representation")
        builder.contentType(ContentType.Application.Json)
    }

    // For pg_graphql endpoints, which reject any Authorization: Bearer value.
    fun restHeaders(builder: HttpRequestBuilder) {
        builder.header("apikey", supabaseServiceKey)
        builder.header("Prefer", "return=representation")
        builder.contentType(ContentType.Application.Json)
    }

    suspend fun graphql(token: String, query: String): com.fasterxml.jackson.databind.JsonNode {
        val resp = http.post(apiUrl) {
            header("Authorization", "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody("""{"query":${om.writeValueAsString(query)}}""")
        }
        return om.readTree(resp.bodyAsText())
    }

    beforeSpec {
        if (!e2eEnabled) return@beforeSpec
        require(java.net.URI(supabaseUrl).host in setOf("localhost", "127.0.0.1")) {
            "Browser fixtures may only be created in local Supabase"
        }

        playwright = Playwright.create()
        browser = playwright.chromium().launch()

        runBlocking {
            // Create admin auth user
            val adminResp = http.post("$supabaseUrl/auth/v1/admin/users") {
                goTrueHeaders(this)
                setBody("""{"email":"$adminEmail","password":"$testPassword","email_confirm":true,"app_metadata":{"is_admin":true}}""")
            }
            adminUserId = om.readTree(adminResp.bodyAsText())["id"].asText()

            // Ensure admin person record exists
            val adminPerson = http.databasePatch("$supabaseUrl/database/persons?auth_user_id=eq.$adminUserId") {
                restHeaders(this)
                setBody("""{"display_name":"E2E Admin"}""")
            }
            adminPersonId = om.readTree(adminPerson.bodyAsText()).single()["_uuid_id"].asText()

            // Sign in as admin
            val tokenResp = http.post(apiUrl) {
                contentType(ContentType.Application.Json)
                setBody("""{"query":"mutation { signIn(input: { email: \"$adminEmail\", password: \"$testPassword\" }) { session { accessToken } } }"}""")
            }
            adminToken = om.readTree(tokenResp.bodyAsText())["data"]["signIn"]["session"]["accessToken"].asText()
            adminToken shouldNotBe null

            // Create the new user's auth account
            val newUserResp = http.post("$supabaseUrl/auth/v1/admin/users") {
                goTrueHeaders(this)
                setBody("""{"email":"$newUserEmail","email_confirm":true,"app_metadata":{"is_admin":false}}""")
            }
            newUserAuthId = om.readTree(newUserResp.bodyAsText())["id"].asText()
            newUserPersonId = om.readTree(
                http.databaseGet("$supabaseUrl/database/persons?auth_user_id=eq.$newUserAuthId&select=_uuid_id") {
                    header("apikey", supabaseServiceKey)
                }.bodyAsText()
            ).firstOrNull()?.get("_uuid_id")?.asText()
            newUserPersonId shouldNotBe null

        }
    }

    afterSpec {
        if (!e2eEnabled) return@afterSpec

        runBlocking {
            for (personId in listOfNotNull(newUserPersonId, adminPersonId)) {
                http.databaseDelete("$supabaseUrl/database/external_identities?person_id=eq.$personId") {
                    header("apikey", supabaseServiceKey)
                }
                http.databaseDelete("$supabaseUrl/database/onboarding_requests?person_id=eq.$personId") {
                    header("apikey", supabaseServiceKey)
                }
                http.databaseDelete("$supabaseUrl/database/persons?_uuid_id=eq.$personId") {
                    header("apikey", supabaseServiceKey)
                }
            }
            for (uid in listOfNotNull(adminUserId, newUserAuthId)) {
                http.delete("$supabaseUrl/auth/v1/admin/users/$uid") {
                    header("Authorization", "Bearer $supabaseServiceJwt")
                    header("apikey", supabaseServiceKey)
                }
            }
        }
        browser.close()
        playwright.close()
        http.close()
    }

    test("new user is gated to /onboard after first sign-in and cannot access app until approved") {
        if (!e2eEnabled) return@test

        // Get a valid session for the new user via server-side token exchange
        val linkResp = http.post("$supabaseUrl/auth/v1/admin/generate_link") {
            goTrueHeaders(this)
            setBody("""{"type":"magiclink","email":"$newUserEmail","redirect_to":"$appUrl/"}""")
        }
        val hashedToken = om.readTree(linkResp.bodyAsText())["hashed_token"].asText()
        // Verify through the public URL (ngrok → backend proxy → Supabase) so the JWT
        // issuer matches what the browser Supabase client expects
        val publicSupabaseUrl = System.getenv("SUPABASE_PUBLIC_URL") ?: appUrl
        val verifyResp = http.post("$publicSupabaseUrl/auth/v1/verify") {
            header("apikey", supabaseAnonKey)
            header("ngrok-skip-browser-warning", "true")
            contentType(ContentType.Application.Json)
            setBody("""{"type":"magiclink","token_hash":"$hashedToken"}""")
        }
        val verifyBody = om.readTree(verifyResp.bodyAsText())
        val userAccessToken = verifyBody["access_token"].asText()
        val userRefreshToken = verifyBody["refresh_token"]?.asText() ?: ""
        val expiresIn = verifyBody["expires_in"]?.asInt() ?: 3600
        val expiresAt = verifyBody["expires_at"]?.asLong() ?: (System.currentTimeMillis() / 1000 + 3600)
        val userInfo = verifyBody["user"]?.toString() ?: "{}"
        userAccessToken shouldNotBe null

        // ── Browser test ────────────────────────────────────────────────────
        // Build the Playwright storage state with the session pre-loaded.
        // supabase-js v2 derives the storage key from the first hostname label.
        val supabaseStorageKey = "sb-${java.net.URI(supabaseUrl).host.substringBefore('.')}-auth-token"
        val sessionJson = om.writeValueAsString(mapOf(
            "access_token" to userAccessToken,
            "refresh_token" to userRefreshToken,
            "expires_in" to expiresIn,
            "expires_at" to expiresAt,
            "token_type" to "bearer",
            "user" to om.readTree(userInfo)
        ))
        val appOrigin = java.net.URI(appUrl).let { "${it.scheme}://${it.host}" +
            if (it.port != -1) ":${it.port}" else "" }

        // Write storage state to a temp file for Playwright to consume
        val storageStateFile = java.io.File.createTempFile("playwright-storage", ".json")
        storageStateFile.writeText(om.writeValueAsString(mapOf(
            "cookies" to emptyList<Any>(),
            "origins" to listOf(mapOf(
                "origin" to appOrigin,
                "localStorage" to listOf(mapOf(
                    "name" to supabaseStorageKey,
                    "value" to sessionJson
                ))
            ))
        )))

        val contextOptions = com.microsoft.playwright.Browser.NewContextOptions()
            .setStorageStatePath(storageStateFile.toPath())
        if (appUrl.contains("ngrok", ignoreCase = true)) {
            // Skip the ngrok browser interstitial without adding this custom
            // header to local cross-origin requests, where it causes a CORS
            // preflight the backend does not need.
            contextOptions.setExtraHTTPHeaders(mapOf("ngrok-skip-browser-warning" to "true"))
        }
        val context: BrowserContext = browser.newContext(contextOptions)
        storageStateFile.delete()
        val page: Page = context.newPage()
        val graphqlErrors = mutableListOf<String>()

        page.onConsoleMessage { message ->
            if (message.type() == "error" || message.type() == "warning") {
                println("[E2E browser console] ${message.type()}: ${message.text()}")
            }
        }
        page.onPageError { error ->
            println("[E2E browser error] $error")
        }
        page.onRequestFailed { request ->
            println("[E2E request failed] ${request.method()} ${request.url()} — ${request.failure()}")
        }
        page.onResponse { response ->
            if (response.url().endsWith("/graphql")) {
                val body = runCatching { response.text() }.getOrNull()
                if (body?.contains("\"errors\"") == true) {
                    graphqlErrors += body
                    println("[E2E GraphQL error] ${response.status()} ${body.take(2000)}")
                }
            }
        }

        page.navigate(appUrl)
        page.waitForLoadState()
        page.waitForTimeout(5000.0)
        val debugUrl = page.url()
        val debugTitle = page.title()
        val debugLocalStorage = page.evaluate("JSON.stringify(Object.fromEntries(Object.entries(localStorage)))")
        // AppShell: loads → reads session from localStorage → queries myOnboardingRequest → redirects
        try {
            page.waitForURL("**/onboard**", com.microsoft.playwright.Page.WaitForURLOptions().setTimeout(10000.0))
        } catch (e: com.microsoft.playwright.TimeoutError) {
            throw RuntimeException("Did not reach /onboard. URL='$debugUrl' title='$debugTitle' localStorage keys=${debugLocalStorage.toString().take(200)}", e)
        }

        // 1. User is on /onboard
        page.url() shouldContain "/onboard"

        // 2. Trying to navigate to /groups redirects back to /onboard
        page.navigate("$appUrl/groups")
        page.waitForURL("**/onboard**", com.microsoft.playwright.Page.WaitForURLOptions().setTimeout(5000.0))
        page.url() shouldContain "/onboard"

        // 3. Fill in the onboarding form
        page.fill("input[type='email']", "notify-$ts@example.com")
        page.fill("input[placeholder='octocat']", "testgithubuser-$ts")
        page.click("button:has-text('Submit for review')")

        // 4. Now on waiting-for-approval screen
        page.waitForSelector("text=Waiting for approval",
            com.microsoft.playwright.Page.WaitForSelectorOptions().setTimeout(5000.0))
        page.content() shouldContain "Waiting for approval"

        // 5. Still can't navigate away
        page.navigate("$appUrl/groups")
        page.waitForURL("**/onboard**",
            com.microsoft.playwright.Page.WaitForURLOptions().setTimeout(5000.0))
        page.url() shouldContain "/onboard"

        // ── Admin approves ───────────────────────────────────────────────────
        val requestsResp = graphql(adminToken!!,
            "{ pendingOnboardingRequests { id person { id } status submittedAt } }")
        val requests = requestsResp["data"]["pendingOnboardingRequests"]
        requests.isArray shouldBe true
        val personGlobalId = java.util.Base64.getEncoder()
            .encodeToString("Person:${newUserPersonId!!}".toByteArray())
        val submitted = requests.filter {
            !it["submittedAt"].isNull && it["person"]["id"].asText() == personGlobalId
        }
        submitted.size shouldBe 1
        val requestId = submitted[0]["id"].asText()

        val approveResult = graphql(adminToken!!,
            "mutation { approveOnboardingRequest(id: \"$requestId\") { onboardingRequest { id status } userErrors { message code field } } }")
        approveResult["errors"] shouldBe null
        approveResult["data"]["approveOnboardingRequest"]["userErrors"].size() shouldBe 0
        approveResult["data"]["approveOnboardingRequest"]["onboardingRequest"]["status"].asText() shouldBe "APPROVED"

        // 6. Reload — user should now access the app
        page.navigate(appUrl)
        page.waitForURL("$appUrl/",
            com.microsoft.playwright.Page.WaitForURLOptions().setTimeout(10000.0))
        page.url() shouldBe "$appUrl/"

        // 7. The non-admin Groups page must actually load, not merely keep its URL.
        val groupsResponse = page.waitForResponse({ it.url().endsWith("/graphql") &&
            it.request().postData()?.contains("GetGroupsWithSummary") == true }) {
            page.navigate("$appUrl/groups")
        }
        groupsResponse.status() shouldBe 200
        val groupsResult = om.readTree(groupsResponse.text())
        groupsResult["errors"] shouldBe null
        groupsResult["data"]["groups"]["edges"].isArray shouldBe true
        page.url() shouldContain "/groups"

        graphqlErrors shouldBe emptyList()
        context.close()
    }
})
