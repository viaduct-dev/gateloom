package com.example.e2e

import com.example.SupabaseService
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.microsoft.playwright.Locator
import com.microsoft.playwright.Page
import com.microsoft.playwright.Playwright
import com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat
import com.microsoft.playwright.options.AriaRole
import dev.viaduct.persistence.runtime.db.PgGraphqlClient
import dev.viaduct.persistence.runtime.db.PgGraphqlEntity
import dev.viaduct.persistence.runtime.db.PgGraphqlFilter
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.delete
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import java.net.URI
import java.util.Base64
import java.util.UUID

/** Real browser -> Gateloom HTTP -> pg-persistence -> Supabase, with no intercepted requests. */
class GroupsPageE2ETest : FunSpec({
    val fixture = GroupPageFixture()
    beforeSpec { fixture.create() }
    afterSpec { fixture.close() }

    test("Groups shows members and external access from the database") {
        fixture.inBrowser { page ->
            fixture.openPage(page, "groups", "GetGroupsWithSummary")
            val card = page.locator("div.rounded-2xl").filter(
                Locator.FilterOptions().setHas(page.getByRole(AriaRole.HEADING,
                    Page.GetByRoleOptions().setName(fixture.groupName).setExact(true))),
            ).first()
            assertThat(card).containsText(fixture.roleName)
            assertThat(card).containsText("2 members")
            card.getByRole(AriaRole.BUTTON, Locator.GetByRoleOptions().setName("Manage")).click()
            assertThat(page.getByText(fixture.memberName, Page.GetByTextOptions().setExact(true))).isVisible()
        }
    }

    test("External Groups shows Discord roles and their linked users") {
        fixture.inBrowser { page ->
            fixture.openPage(page, "external-groups", "GetExternalGroupsPage")
            val card = page.locator("div.rounded-3xl").filter(
                Locator.FilterOptions().setHas(page.getByRole(AriaRole.HEADING,
                    Page.GetByRoleOptions().setName(fixture.roleName).setExact(true))),
            ).first()
            assertThat(card).containsText(fixture.groupName)
            card.getByRole(AriaRole.BUTTON, Locator.GetByRoleOptions().setName("View Users")).click()
            assertThat(page.getByText(fixture.memberName, Page.GetByTextOptions().setExact(true))).isVisible()
        }
    }

    test("a group created in the browser is still present after reloading") {
        fixture.inBrowser { page ->
            fixture.openPage(page, "groups", "GetGroupsWithSummary")
            page.getByRole(AriaRole.BUTTON, Page.GetByRoleOptions().setName("+ Create Group")).click()
            page.getByPlaceholder("Group name").fill(fixture.createdGroupName)
            val response = page.waitForResponse({ it.url().endsWith("/graphql") &&
                it.request().postData()?.contains("mutation CreateGroup") == true }) {
                page.getByRole(AriaRole.BUTTON, Page.GetByRoleOptions().setName("Create").setExact(true)).click()
            }
            val result = fixture.readResponse(response.text())
            val payload = result["data"]["createGroup"]
            payload["group"]?.get("id")?.asText()?.let { fixture.rememberCreatedGroup(it) }
            payload["userErrors"].size() shouldBe 0
            fixture.openPage(page, "groups", "GetGroupsWithSummary")
            assertThat(page.getByRole(AriaRole.HEADING,
                Page.GetByRoleOptions().setName(fixture.createdGroupName).setExact(true))).isVisible()
        }
    }
})

internal class GroupPageFixture {
    private val suffix = UUID.randomUUID().toString()
    private val supabaseUrl = System.getenv("SUPABASE_URL") ?: "http://127.0.0.1:54321"
    val appUrl = System.getenv("E2E_APP_URL") ?: "http://localhost:5173"
    private val anonKey = requireNotNull(System.getenv("SUPABASE_ANON_KEY"))
    private val serviceKey = requireNotNull(System.getenv("SUPABASE_SERVICE_ROLE_KEY"))
    private val serviceJwt = System.getenv("SUPABASE_SERVICE_ROLE_JWT") ?: serviceKey
    private val email = "pages-$suffix@example.com"
    private val password = "PageTestPassword123!"
    private val mapper = jacksonObjectMapper()
    private val http = HttpClient(CIO)
    private val db = requireNotNull(SupabaseService(supabaseUrl, anonKey, http).createServiceClient(http))
    private val graphql = PgGraphqlClient(http, "$supabaseUrl/graphql/v1")
    private var authUserId: String? = null
    private val personIds = mutableListOf<String>()
    private val groupIds = mutableListOf<String>()
    private val externalGroupIds = mutableListOf<String>()
    val serverGlobalIds = mutableListOf<String>()
    val groupName = "Browser group $suffix"
    val roleName = "Browser role $suffix"
    val memberName = "Browser member $suffix"
    val createdGroupName = "Created in browser $suffix"

    suspend fun create() {
        require(URI(supabaseUrl).host in setOf("localhost", "127.0.0.1")) {
            "Browser fixtures may only be created in local Supabase"
        }
        val response = http.post("$supabaseUrl/auth/v1/admin/users") {
            header("Authorization", "Bearer $serviceJwt")
            header("apikey", serviceKey)
            contentType(ContentType.Application.Json)
            setBody(mapper.writeValueAsString(mapOf(
                "email" to email, "password" to password, "email_confirm" to true,
                "app_metadata" to mapOf("is_admin" to true),
            )))
        }
        check(response.status.value in 200..299) { "Could not create browser test user: ${response.status}" }
        authUserId = mapper.readTree(response.bodyAsText())["id"].asText()
        val owner = db.getPersonsByAuthUserId(listOf(authUserId!!)).single()
        personIds += owner.id
        val member = db.createPerson(memberName, "member-$suffix@example.com")
        personIds += member.id
        val group = db.createGroup(groupName, "Browser regression fixture", authUserId!!)
        groupIds += group.id
        db.addGroupMember(group.id, member.id)
        val server = db.createDiscordOrgGroup("server-$suffix", "Browser server $suffix").first
        externalGroupIds += server.id
        serverGlobalIds += Base64.getEncoder().encodeToString("DiscordServer:${server.id}".toByteArray())
        val secondServer = db.createDiscordOrgGroup("second-server-$suffix", "Second browser server $suffix").first
        externalGroupIds += secondServer.id
        serverGlobalIds += Base64.getEncoder().encodeToString("DiscordServer:${secondServer.id}".toByteArray())
        val role = db.createDiscordServerRoleGroup(server.id, "role-$suffix", roleName).first
        externalGroupIds += role.id
        db.createDiscordServerRoleMembership(role.id, group.id)
    }

    fun inBrowser(block: (Page) -> Unit) {
        Playwright.create().use { playwright ->
            playwright.chromium().launch().use { browser ->
                browser.newContext().use { context ->
                    val page = context.newPage()
                    page.navigate("$appUrl/auth")
                    page.getByPlaceholder("Email", Page.GetByPlaceholderOptions().setExact(true)).fill(email)
                    page.getByPlaceholder("Password", Page.GetByPlaceholderOptions().setExact(true)).fill(password)
                    page.getByRole(AriaRole.BUTTON, Page.GetByRoleOptions().setName("Sign in").setExact(true)).click()
                    page.waitForURL("$appUrl/")
                    block(page)
                }
            }
        }
    }

    fun openPage(page: Page, path: String, operation: String) {
        var response = page.waitForResponse({ it.url().endsWith("/graphql") &&
            it.request().postData()?.contains(operation) == true }) {
            page.navigate("$appUrl/$path")
        }
        response.status() shouldBe 200
        var data = readResponse(response.text())["data"]
        while (data["groups"]["pageInfo"]["hasNextPage"].asBoolean()) {
            response = page.waitForResponse({ it.url().endsWith("/graphql") &&
                it.request().postData()?.contains(operation) == true }) {
                page.getByRole(AriaRole.BUTTON, Page.GetByRoleOptions().setName("Load more groups")).click()
            }
            response.status() shouldBe 200
            data = readResponse(response.text())["data"]
        }
    }

    fun readResponse(body: String): JsonNode = mapper.readTree(body).also {
        it["errors"]?.toString() shouldBe null
    }

    fun rememberCreatedGroup(globalId: String) {
        groupIds += String(Base64.getDecoder().decode(globalId)).substringAfter("Group:")
    }

    suspend fun close() {
        try {
            for (id in groupIds.asReversed()) db.deleteGroupAndDependencies(id)
            for (id in externalGroupIds.asReversed()) {
                graphql.delete(PgGraphqlEntity("SyncJob"), PgGraphqlFilter.eq("externalGroupId", id),
                    atMost = 100, headers = mapOf("apikey" to serviceKey, "Authorization" to "Bearer $serviceJwt"))
                // Discord server details have a restrictive foreign key, unlike role details.
                graphql.delete(PgGraphqlEntity("DiscordOrgGroups"), PgGraphqlFilter.eq("id", id),
                    atMost = 1, headers = mapOf("apikey" to serviceKey, "Authorization" to "Bearer $serviceJwt"))
                db.deleteExternalGroup(id)
            }
            for (id in personIds.asReversed()) {
                graphql.delete(PgGraphqlEntity("OnboardingRequest"), PgGraphqlFilter.eq("personId", id),
                    atMost = 1, headers = mapOf("apikey" to serviceKey, "Authorization" to "Bearer $serviceJwt"))
                db.deletePerson(id)
            }
            authUserId?.let { id ->
                val response = http.delete("$supabaseUrl/auth/v1/admin/users/$id") {
                    header("Authorization", "Bearer $serviceJwt")
                    header("apikey", serviceKey)
                }
                check(response.status.value in 200..299) { "Could not delete browser test user: ${response.status}" }
            }
        } finally {
            http.close()
        }
    }
}
