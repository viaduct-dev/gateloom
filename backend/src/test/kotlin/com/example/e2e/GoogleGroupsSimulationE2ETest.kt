package com.example.e2e

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.microsoft.playwright.Page
import com.microsoft.playwright.Playwright
import com.microsoft.playwright.options.AriaRole
import com.example.sync.GoogleGroupSimulation
import com.pulumi.automation.LocalWorkspace
import com.pulumi.automation.LocalWorkspaceOptions
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfSystemProperty
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.sql.DriverManager
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.Base64
import java.util.UUID

/** Real browser -> scoped GraphQL -> Supabase/RLS -> worker -> local Pulumi state. */
@EnabledIfSystemProperty(named = "e2e.tests.enabled", matches = "true")
@EnabledIfEnvironmentVariable(named = "E2E_GOOGLE_SIMULATION", matches = "true")
class GoogleGroupsSimulationE2ETest {
    @Test
    fun `Google simulation preserves ownership across the complete browser membership workflow`() {
        val om = jacksonObjectMapper()
        val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()
        val api = System.getenv("E2E_API_URL") ?: "http://localhost:10000/graphql"
        val app = System.getenv("E2E_APP_URL") ?: "http://localhost:5173"
        val supabase = System.getenv("SUPABASE_URL") ?: "http://127.0.0.1:54321"
        val key = requireNotNull(System.getenv("SUPABASE_SERVICE_ROLE_KEY"))
        val jwt = requireNotNull(System.getenv("SUPABASE_SERVICE_ROLE_JWT"))
        val password = "GoogleSimulationTest123!"
        val suffix = UUID.randomUUID().toString().take(8)
        val users = mutableListOf<String>()
        val groups = mutableListOf<String>()
        val people = mutableListOf<String>()
        var asset: String? = null
        fun request(url: String, method: String = "GET", body: Any? = null, token: String? = null): JsonNode {
            val builder = HttpRequest.newBuilder(URI(url)).timeout(Duration.ofSeconds(90))
                .header("Content-Type", "application/json").header("apikey", key)
            token?.let { builder.header("Authorization", "Bearer $it") }
            if (URI(url).path.startsWith("/rest/v1/") && !URI(url).path.startsWith("/rest/v1/rpc/")) {
                val table = URI(url).path.substringAfter("/rest/v1/")
                builder.header("Accept-Profile", com.example.HistoricalTenantTables.schemaFor(table))
                builder.header("Content-Profile", com.example.HistoricalTenantTables.schemaFor(table))
            }
            builder.method(method, body?.let { HttpRequest.BodyPublishers.ofString(om.writeValueAsString(it)) }
                ?: HttpRequest.BodyPublishers.noBody())
            val response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString())
            check(response.statusCode() in 200..299) { "$method ${URI(url).path} failed: ${response.statusCode()} ${response.body()}" }
            return if (response.body().isBlank()) om.nullNode() else om.readTree(response.body())
        }
        fun graphql(token: String, query: String): JsonNode = request("$api/google", "POST", mapOf("query" to query), token)
        fun gid(type: String, id: String) = Base64.getEncoder().encodeToString("$type:$id".toByteArray())
        fun createUser(label: String): Pair<String, String> {
            val email = "google-e2e-$label-$suffix@example.com"
            val user = request("$supabase/auth/v1/admin/users", "POST", mapOf(
                "email" to email, "password" to password, "email_confirm" to true,
                "app_metadata" to mapOf("is_admin" to false),
            ), jwt)
            val id = requireNotNull(user["id"]).asText()
            users += id
            return id to email
        }
        val uiOperations = setOf(
            "GetDashboardGroups", "GetExternalGroupsPermissions", "GetExternalGroupsPage",
            "GetExternalGitHubGroups", "GetExternalDiscordGroups", "GetExternalGoogleWorkspaces",
        )
        val uiErrors = mutableListOf<String>()
        fun monitorUi(page: Page): MutableSet<String> {
            val completed = mutableSetOf<String>()
            // Read bodies after completion, before a navigation can discard in-flight responses.
            page.onRequestFinished { request ->
                val response = request.response() ?: return@onRequestFinished
                if (response.url().startsWith(api) && response.request().method() == "POST") {
                    val query = om.readTree(response.request().postData() ?: "{}").path("query").asText()
                    val operation = uiOperations.firstOrNull { Regex("\\b$it\\b").containsMatchIn(query) }
                    if (operation != null) {
                        val result = om.readTree(response.text())
                        if (response.status() != 200 || result.path("errors").size() > 0) {
                            uiErrors += "$operation: HTTP ${response.status()} $result"
                        }
                        completed += operation
                    }
                }
            }
            return completed
        }
        fun assertUiQueries(page: Page, completed: Set<String>, expected: Set<String>) {
            page.waitForCondition { completed.containsAll(expected) }
            assertTrue(uiErrors.isEmpty(), uiErrors.joinToString("\n"))
        }
        val databaseUrl = System.getenv("E2E_DATABASE_URL") ?: "jdbc:postgresql://127.0.0.1:54322/postgres"
        require(databaseUrl.startsWith("jdbc:postgresql://127.0.0.1:") || databaseUrl.startsWith("jdbc:postgresql://localhost:")) {
            "Google simulation regression requires a local PostgreSQL database"
        }
        DriverManager.getConnection(databaseUrl, "postgres", "postgres").use { db ->
            db.createStatement().use { it.execute("SET search_path = core, google, discord, github, asana, buffer, public, extensions") }
            fun sql(query: String, vararg values: String): String? = db.prepareStatement(query).use { statement ->
                values.forEachIndexed { index, value -> statement.setString(index + 1, value) }
                if (statement.execute()) statement.resultSet.use { if (it.next()) it.getString(1) else null } else null
            }
            fun queueSnapshot(): Map<String, String> = db.createStatement().use { statement ->
                statement.executeQuery("SELECT _uuid_id, status FROM sync_jobs WHERE group_type <> 'GOOGLE_GROUP'").use { rows ->
                    buildMap { while (rows.next()) put(rows.getString(1), rows.getString(2)) }
                }
            }
            fun group(name: String, creator: String): String = requireNotNull(sql(
                "INSERT INTO groups(name,created_by) VALUES (?,?::uuid) RETURNING _uuid_id", name, creator,
            )).also { groups += it }
            fun person(userId: String) = requireNotNull(sql("SELECT _uuid_id FROM persons WHERE auth_user_id=?::uuid", userId))
            fun identity(personId: String, email: String) { sql(
                "INSERT INTO external_identities(person_id,provider,external_user_id,external_username) VALUES (?::uuid,'google',?,?)",
                personId, email, email,
            ) }
            fun grant(groupId: String, tenant: String, permission: String) { sql(
                "INSERT INTO tenant_asset_policies(tenant_asset_id,group_id,permission) SELECT _uuid_id,?::uuid,? FROM tenant_assets WHERE tenant_name=?",
                groupId, permission, tenant,
            ) }
            fun latest(afterId: String? = null, status: String = "SUCCEEDED", retrying: Boolean = false): JsonNode {
                val deadline = System.nanoTime() + Duration.ofSeconds(90).toNanos()
                var job: JsonNode = om.nullNode()
                while (System.nanoTime() < deadline) {
                    job = request("$supabase/rest/v1/sync_jobs?external_group_id=eq.$asset&order=created_at.desc&limit=1").firstOrNull() ?: om.nullNode()
                    if (job.path("_uuid_id").asText() != afterId && job.path("status").asText() == status) return job
                    if (status == "SUCCEEDED" && job.path("status").asText() in
                        (if (retrying) setOf("EXHAUSTED", "ABANDONED") else setOf("FAILED", "EXHAUSTED", "ABANDONED"))) {
                        fail<Unit>("Sync failed: $job")
                    }
                    Thread.sleep(250)
                }
                fail<Unit>("Timed out waiting for $status: $job")
                return job
            }
            fun managedMembers(): Set<String> {
                val options = LocalWorkspaceOptions.builder().environmentVariables(mapOf(
                    "PULUMI_BACKEND_URL" to requireNotNull(System.getenv("E2E_PULUMI_BACKEND_URL")),
                    "PULUMI_CONFIG_PASSPHRASE" to "", "PULUMI_SKIP_UPDATE_CHECK" to "true",
                )).build()
                return LocalWorkspace.selectStack(GoogleGroupSimulation.PROJECT, "group-$asset", { _ -> }, options).use {
                    GoogleGroupSimulation.managedMemberships(it.exportStack().deployment()).keys
                }
            }
            val queuedBefore = queueSnapshot()
            Playwright.create().use { playwright ->
                playwright.chromium().launch().use { browser ->
                    var page: Page? = null
                    try {
                        val mode = request(api, "POST", mapOf("query" to "query { supabaseConfig { url } }"))
                        assertFalse(mode.has("errors"), mode.toString())
                        assertNull(sql("SELECT id FROM google_org_groups WHERE domain='gateloom.test' AND provider_group_id='gateloom-simulated-docs'"),
                            "Use an empty simulation registration for this isolated regression; existing targets are never modified")
                        val (editorId, editorEmail) = createUser("editor")
                        val (viewerId, viewerEmail) = createUser("viewer")
                        val editorPerson = person(editorId)
                        val engineering = group("Google E2E Engineering $suffix", editorId)
                        val staff = group("Google E2E Staff $suffix", editorId)
                        val viewers = group("Google E2E Viewers $suffix", viewerId)
                        grant(engineering, "google", "EDITOR")
                        grant(engineering, "default", "VIEWER")
                        grant(viewers, "google", "VIEWER")
                        grant(viewers, "default", "VIEWER")
                        identity(editorPerson, "alice@gateloom.test")
                        // Keep the account onboarded while the missing-Google-identity case
                        // temporarily removes its Google connection.
                        sql(
                            "INSERT INTO external_identities(person_id,provider,external_user_id,external_username) VALUES (?::uuid,'github',?,?)",
                            editorPerson, "google-e2e-$suffix", "google-e2e-$suffix",
                        )
                        identity(person(viewerId), "viewer@gateloom.test")
                        for (email in listOf("owner@gateloom.test", "unmanaged@gateloom.test")) {
                            val id = requireNotNull(sql("INSERT INTO persons(email,display_name) VALUES (?,?) RETURNING _uuid_id", "e2e-$suffix-$email", "Google E2E $email"))
                            people += id
                            identity(id, email)
                            sql("INSERT INTO group_members(group_id,person_id) VALUES (?::uuid,?::uuid)", engineering, id)
                        }
                        val editorToken = request("$supabase/auth/v1/token?grant_type=password", "POST", mapOf("email" to editorEmail, "password" to password)).path("access_token").asText()
                        val viewerToken = request("$supabase/auth/v1/token?grant_type=password", "POST", mapOf("email" to viewerEmail, "password" to password)).path("access_token").asText()
                        assertTrue(graphql(editorToken, "query { googleGroupSimulation }").path("data").path("googleGroupSimulation").asBoolean())
                        page = browser.newPage()
                        val editorQueries = monitorUi(page)
                        page.onPageError { println("Browser error: $it") }
                        page.onRequestFailed { println("Browser request failed: ${it.url()} ${it.failure()}") }
                        page.setDefaultTimeout(30_000.0)
                        page.navigate("$app/auth")
                        page.getByPlaceholder("Email").fill(editorEmail)
                        page.getByPlaceholder("Password").fill(password)
                        page.getByRole(AriaRole.BUTTON, Page.GetByRoleOptions().setName("Sign in").setExact(true)).click()
                        page.waitForURL("$app/")
                        assertUiQueries(page, editorQueries, setOf("GetDashboardGroups"))
                        page.getByRole(AriaRole.HEADING, Page.GetByRoleOptions().setName("Active Groups").setExact(true)).waitFor()
                        page.navigate("$app/external-groups")
                        val panel = page.locator("section[aria-labelledby='google-groups-heading']")
                        assertUiQueries(page, editorQueries, uiOperations)
                        val providerCard = page.getByText("Connected Providers", Page.GetByTextOptions().setExact(true)).locator("..")
                        providerCard.getByText("0", com.microsoft.playwright.Locator.GetByTextOptions().setExact(true)).waitFor()
                        panel.getByRole(AriaRole.BUTTON, com.microsoft.playwright.Locator.GetByRoleOptions().setName("Use sample group")).click()
                        panel.getByRole(AriaRole.BUTTON, com.microsoft.playwright.Locator.GetByRoleOptions().setName("Register Google Group")).click()
                        panel.getByText("Sample Docs Access", com.microsoft.playwright.Locator.GetByTextOptions().setExact(true)).waitFor()
                        providerCard.getByText("Google", com.microsoft.playwright.Locator.GetByTextOptions().setExact(true)).waitFor()
                        providerCard.getByText("1", com.microsoft.playwright.Locator.GetByTextOptions().setExact(true)).waitFor()
                        val connected = request(api, "POST", mapOf("query" to "query { dashboardSummary { connectedProviders connectedProviderCount externalGroupCount mappedRelationshipCount } }"), editorToken)
                            .path("data").path("dashboardSummary")
                        assertEquals(listOf("google"), connected.path("connectedProviders").map { it.asText() })
                        assertEquals(1, connected.path("connectedProviderCount").asInt())
                        assertEquals(1, connected.path("externalGroupCount").asInt())
                        assertEquals(0, connected.path("mappedRelationshipCount").asInt(), "Registration connects Google before any internal mapping exists")
                        page.navigate("$app/")
                        page.getByText("Connected Providers", Page.GetByTextOptions().setExact(true)).locator("..")
                            .getByText("Google", com.microsoft.playwright.Locator.GetByTextOptions().setExact(true)).waitFor()
                        page.navigate("$app/external-groups")
                        panel.getByText("Sample Docs Access", com.microsoft.playwright.Locator.GetByTextOptions().setExact(true)).waitFor()
                        asset = requireNotNull(sql("SELECT id FROM google_org_groups WHERE domain='gateloom.test' AND provider_group_id='gateloom-simulated-docs'"))
                        val targetId = gid("GoogleGroup", requireNotNull(asset))
                        val duplicate = graphql(editorToken, """mutation { registerGoogleGroup(input:{domain:"gateloom.test",email:"docs@gateloom.test"}) { googleGroup { id } userErrors { message } } }""")
                        assertEquals(targetId, duplicate.path("data").path("registerGoogleGroup").path("googleGroup").path("id").asText(), duplicate.toString())
                        val select = panel.getByLabel("Add Gateloom group to Sample Docs Access")
                        // The group selector is independently paginated; fixtures may be beyond page 1.
                        while (select.locator("option[value='${gid("Group", engineering)}']").count() == 0 && panel.getByText("Load more Gateloom groups").count() > 0) {
                            panel.getByText("Load more Gateloom groups").click()
                            page.waitForTimeout(250.0)
                        }
                        select.selectOption(gid("Group", engineering))
                        var job = latest()
                        assertTrue(job.path("plan_summary").asText().contains("add: alice@gateloom.test"), job.toString())
                        assertEquals(setOf("alice@gateloom.test"), managedMembers())
                        assertFalse(job.path("plan_summary").asText().contains("managed: owner@"), job.toString())
                        assertEquals("HEALTHY", sql("SELECT sync_status FROM google_org_memberships WHERE external_group_id=?::uuid", requireNotNull(asset)))
                        panel.getByRole(AriaRole.BUTTON, com.microsoft.playwright.Locator.GetByRoleOptions().setName("Preview").setExact(true)).click()
                        job = latest(job.path("_uuid_id").asText())
                        assertEquals("PREVIEW_ASSET", job.path("action").asText())
                        assertTrue(job.path("plan_summary").asText().contains("add: none; remove: none"), job.toString())
                        assertEquals(setOf("alice@gateloom.test"), managedMembers(), "Preview must not change membership state")
                        select.selectOption(gid("Group", staff))
                        job = latest(job.path("_uuid_id").asText())
                        assertTrue(job.path("plan_summary").asText().contains("add: none; remove: none"), job.toString())
                        val engineeringMapping = panel.locator("div.flex.items-center").filter(com.microsoft.playwright.Locator.FilterOptions().setHasText("Google E2E Engineering $suffix"))
                        engineeringMapping.getByRole(AriaRole.BUTTON, com.microsoft.playwright.Locator.GetByRoleOptions().setName("Remove")).click()
                        job = latest(job.path("_uuid_id").asText())
                        assertTrue(job.path("plan_summary").asText().contains("managed: alice@gateloom.test"), job.toString())
                        // Real scoped resolvers/RLS must deny a non-admin viewer's mutations.
                        val denied = graphql(viewerToken, """mutation { syncGoogleGroup(externalGroupId:"$targetId") { userErrors { message } } }""")
                        assertTrue(denied.path("data").path("syncGoogleGroup").path("userErrors").size() > 0, denied.toString())
                        assertFalse(graphql(viewerToken, "query { googleGroups { id } }").has("errors"))
                        val staffMembershipId = gid("GoogleGroupMembership", requireNotNull(sql(
                            "SELECT id FROM google_org_memberships WHERE external_group_id=?::uuid AND group_id=?::uuid", requireNotNull(asset), staff,
                        )))
                        val restrictedMutations = mapOf(
                            "registerGoogleGroup" to """registerGoogleGroup(input:{domain:"gateloom.test",email:"docs@gateloom.test"})""",
                            "createGoogleGroupMembership" to """createGoogleGroupMembership(input:{externalGroupId:"$targetId",groupId:"${gid("Group", engineering)}"})""",
                            "deleteGoogleGroupMembership" to """deleteGoogleGroupMembership(input:{membershipId:"$staffMembershipId"})""",
                        )
                        for ((field, mutation) in restrictedMutations) {
                            val response = graphql(viewerToken, "mutation { $mutation { userErrors { message } } }")
                            assertTrue(response.path("data").path(field).path("userErrors").size() > 0, response.toString())
                        }
                        browser.newPage().use { viewerPage ->
                            val viewerQueries = monitorUi(viewerPage)
                            viewerPage.navigate("$app/auth")
                            viewerPage.getByPlaceholder("Email").fill(viewerEmail)
                            viewerPage.getByPlaceholder("Password").fill(password)
                            viewerPage.getByRole(AriaRole.BUTTON, Page.GetByRoleOptions().setName("Sign in").setExact(true)).click()
                            viewerPage.waitForURL("$app/")
                            assertUiQueries(viewerPage, viewerQueries, setOf("GetDashboardGroups"))
                            viewerPage.getByRole(AriaRole.HEADING, Page.GetByRoleOptions().setName("Active Groups").setExact(true)).waitFor()
                            viewerPage.navigate("$app/external-groups")
                            viewerPage.getByText("Sample Docs Access", Page.GetByTextOptions().setExact(true)).waitFor()
                            assertUiQueries(viewerPage, viewerQueries, uiOperations)
                            assertEquals(0, viewerPage.getByRole(AriaRole.BUTTON, Page.GetByRoleOptions().setName("Register Google Group")).count())
                            assertEquals(0, viewerPage.getByRole(AriaRole.BUTTON, Page.GetByRoleOptions().setName("Sync membership")).count())
                        }
                        // Missing identities fail visibly and leave existing managed state intact.
                        sql("DELETE FROM external_identities WHERE person_id=?::uuid AND provider='google'", editorPerson)
                        panel.getByRole(AriaRole.BUTTON, com.microsoft.playwright.Locator.GetByRoleOptions().setName("Sync membership")).click()
                        val failed = latest(job.path("_uuid_id").asText(), "FAILED")
                        assertTrue(failed.path("last_error").asText().contains("Missing or invalid Google identities"), failed.toString())
                        assertEquals(setOf("alice@gateloom.test"), managedMembers(), "Failed validation must not revoke existing membership")
                        identity(editorPerson, "alice@gateloom.test")
                        // Retry the existing job rather than create another active reconciliation.
                        sql("UPDATE sync_jobs SET next_retry_at=NOW() WHERE _uuid_id=?::uuid", failed.path("_uuid_id").asText())
                        job = latest(retrying = true)
                        assertEquals(2, job.path("attempt_count").asInt())
                        assertTrue(job.path("plan_summary").asText().contains("add: none; remove: none"), job.toString())
                        val staffMapping = panel.locator("div.flex.items-center").filter(com.microsoft.playwright.Locator.FilterOptions().setHasText("Google E2E Staff $suffix"))
                        staffMapping.getByRole(AriaRole.BUTTON, com.microsoft.playwright.Locator.GetByRoleOptions().setName("Remove")).click()
                        job = latest(job.path("_uuid_id").asText())
                        assertTrue(job.path("plan_summary").asText().contains("remove: alice@gateloom.test; managed: none"), job.toString())
                        assertTrue(job.path("plan_summary").asText().contains("organization members preserved: owner@gateloom.test, unmanaged@gateloom.test"), job.toString())
                        assertEquals(0, sql("SELECT count(*) FROM google_org_memberships WHERE external_group_id=?::uuid", requireNotNull(asset))!!.toInt())
                        providerCard.getByText("Google", com.microsoft.playwright.Locator.GetByTextOptions().setExact(true)).waitFor()
                        providerCard.getByText("1", com.microsoft.playwright.Locator.GetByTextOptions().setExact(true)).waitFor()
                        assertTrue(managedMembers().isEmpty())
                        assertEquals(queuedBefore, queueSnapshot(), "Unrelated provider jobs must remain untouched")
                        // Switch identities in the same SPA. Hold the next provider response so
                        // cached editor data/permissions cannot be hidden by a quick refetch.
                        page.getByRole(AriaRole.BUTTON, Page.GetByRoleOptions().setName("Sign out").setExact(true)).click()
                        page.waitForURL("$app/auth")
                        page.getByPlaceholder("Email").fill(viewerEmail)
                        page.getByPlaceholder("Password").fill(password)
                        page.getByRole(AriaRole.BUTTON, Page.GetByRoleOptions().setName("Sign in").setExact(true)).click()
                        page.waitForURL("$app/")
                        val pendingProviderReads = mutableListOf<com.microsoft.playwright.Route>()
                        page.route("$api/google") { route ->
                            if (route.request().postData()?.contains("query GetGoogleGroups") == true) {
                                pendingProviderReads += route
                            } else route.resume()
                        }
                        page.navigate("$app/external-groups")
                        page.waitForCondition { pendingProviderReads.isNotEmpty() }
                        page.getByText("Loading Google Groups…", Page.GetByTextOptions().setExact(true)).waitFor()
                        assertEquals(0, panel.getByRole(AriaRole.BUTTON, com.microsoft.playwright.Locator.GetByRoleOptions().setName("Register Google Group")).count())
                        assertEquals(0, panel.getByRole(AriaRole.BUTTON, com.microsoft.playwright.Locator.GetByRoleOptions().setName("Sync membership")).count())
                        page.unroute("$api/google")
                        pendingProviderReads.forEach { it.resume() }
                        panel.getByText("Sample Docs Access", com.microsoft.playwright.Locator.GetByTextOptions().setExact(true)).waitFor()
                        assertTrue(uiErrors.isEmpty(), uiErrors.joinToString("\n"))
                        println("Google browser regression passed: same-tab identity isolation with delayed provider response, scoped provider reads, viewer dashboard without restricted rosters, non-admin editor, registration/idempotency, automatic sync, preview, overlapping mappings, viewer denial, identity failure/retry, final removal, and unrelated queue isolation")
                    } catch (e: Exception) {
                        page?.let {
                            val screenshot = Path.of("build/reports/tests/google-simulation-e2e-failure.png")
                            Files.createDirectories(screenshot.parent)
                            it.screenshot(Page.ScreenshotOptions().setPath(screenshot).setFullPage(true))
                            println("Browser state at failure: " + it.locator("body").innerText().take(5000))
                        }
                        throw e
                    } finally {
                        page?.close()
                        asset?.let { id ->
                            val options = LocalWorkspaceOptions.builder().environmentVariables(mapOf(
                                "PULUMI_BACKEND_URL" to requireNotNull(System.getenv("E2E_PULUMI_BACKEND_URL")),
                                "PULUMI_CONFIG_PASSPHRASE" to "", "PULUMI_SKIP_UPDATE_CHECK" to "true",
                            )).build()
                            LocalWorkspace.createOrSelectStack(GoogleGroupSimulation.PROJECT, "group-$id", { _ -> }, options).use { stack ->
                                stack.destroy()
                                stack.workspace().removeStack(stack.name())
                            }
                            sql("DELETE FROM google_org_memberships WHERE external_group_id=?::uuid", id)
                            sql("DELETE FROM external_group_accesses WHERE external_group_id=?::uuid", id)
                            sql("DELETE FROM sync_jobs WHERE external_group_id=?::uuid", id)
                            sql("DELETE FROM google_org_groups WHERE id=?::uuid", id)
                            sql("DELETE FROM external_groups WHERE _uuid_id=?::uuid", id)
                        }
                        for (id in groups) {
                            sql("DELETE FROM tenant_asset_policies WHERE group_id=?::uuid", id)
                            sql("DELETE FROM group_members WHERE group_id=?::uuid", id)
                            sql("DELETE FROM groups WHERE _uuid_id=?::uuid", id)
                        }
                        for (id in users.map { person(it) } + people) {
                            sql("DELETE FROM onboarding_requests WHERE person_id=?::uuid", id)
                            sql("DELETE FROM external_identities WHERE person_id=?::uuid", id)
                            sql("DELETE FROM persons WHERE _uuid_id=?::uuid", id)
                        }
                        for (id in users) request("$supabase/auth/v1/admin/users/$id", "DELETE", token = jwt)
                    }
                }
            }
        }
    }
}
