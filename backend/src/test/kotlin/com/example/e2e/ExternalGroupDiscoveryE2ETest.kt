package com.example.e2e

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.microsoft.playwright.Request
import com.microsoft.playwright.Page
import com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat
import com.microsoft.playwright.options.AriaRole
import com.microsoft.playwright.options.LoadState
import com.microsoft.playwright.options.RequestOptions
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.collections.shouldContainAll

/**
 * Browser -> real Ktor/Viaduct HTTP -> real Supabase. Provider HTTP APIs use fixtures.
 * Start Vite with VITE_GRAPHQL_ENDPOINT=http://localhost:10002/graphql on port 5174,
 * then run ./gradlew externalGroupDiscoveryE2eTest. No separate backend is needed.
 */
class ExternalGroupDiscoveryE2ETest : FunSpec({
    val fixture = GroupPageFixture()
    val backend = ExternalGroupTestServer()
    beforeSpec {
        backend.start()
        fixture.create()
    }
    afterSpec {
        try { fixture.close() } finally { backend.close() }
    }

    test("External Groups combines discovery and matches independent live queries") {
        fixture.inBrowser { page ->
            val requests = mutableListOf<Request>()
            page.onRequest { if (it.url().endsWith("/graphql")) requests += it }
            val discovery = page.waitForResponse({
                it.url().endsWith("/graphql") &&
                    it.request().postData()?.contains("query GetExternalGroupDiscovery") == true
            }) {
                page.navigate("${fixture.appUrl}/external-groups")
            }
            val data = fixture.readResponse(discovery.text())["data"]
            data["availableGitHubOrgs"][0]["org"].asText() shouldBe "fixture-org"
            data["discordGuilds"][0]["name"].asText() shouldBe "Available Discord server"
            page.waitForLoadState(LoadState.NETWORKIDLE)
            requests.mapNotNull { request ->
                Regex("query (GetExternalGroupsPage|GetExternalGroupDiscovery|GetAvailableGitHubOrgs|GetDiscordGuilds|DiscordRolesForServer)\\b")
                    .find(request.postData().orEmpty())?.groupValues?.get(1)
            } shouldBe listOf("GetExternalGroupsPage", "GetExternalGroupDiscovery")

            val mapper = jacksonObjectMapper()
            val variables = mapper.readTree(discovery.request().postData())["variables"]
            variables.map { it.asText() } shouldContainAll fixture.serverGlobalIds

            fun independent(selection: String, variables: Map<String, String> = emptyMap()): JsonNode {
                val query = if (variables.isEmpty()) "query { $selection }"
                    else "query(${'$'}serverId: ID!) { $selection }"
                val response = page.request().post(discovery.url(), RequestOptions.create()
                    .setHeader("Authorization", discovery.request().headerValue("Authorization"))
                    .setHeader("X-User-Id", discovery.request().headerValue("X-User-Id"))
                    .setData(mapOf("query" to query, "variables" to variables)))
                response.status() shouldBe 200
                return fixture.readResponse(response.text())["data"]
            }
            data["availableGitHubOrgs"] shouldBe independent(
                "availableGitHubOrgs { org teams { id slug name description membersCount } }",
            )["availableGitHubOrgs"]
            data["discordGuilds"] shouldBe independent(
                "discordGuilds { id name guildId createdAt }",
            )["discordGuilds"]
            variables.fields().forEach { (alias, serverId) ->
                data[alias][0]["name"].asText() shouldBe "Available Discord role"
                data[alias] shouldBe independent(
                    "discordRolesForServer(serverId: ${'$'}serverId) { id roleId name serverId }",
                    mapOf("serverId" to serverId.asText()),
                )["discordRolesForServer"]
            }
        }
    }

    listOf(
        Triple("people", "GetPeoplePage", setOf("persons", "externalIdentities", "pendingOnboardingRequests")),
        Triple("import", "GetImportPage", setOf("orgTeams", "githubTeams", "persons")),
        Triple("provisioning", "GetProvisioningPage", setOf("orgTeams", "githubTeams")),
    ).forEach { (path, operation, fields) ->
        test("$path combines page reads over live GraphQL HTTP") {
            fixture.inBrowser { page ->
                page.waitForLoadState(LoadState.NETWORKIDLE)
                val requests = mutableListOf<Request>()
                page.onRequest { if (it.url().endsWith("/graphql")) requests += it }
                val response = page.waitForResponse({
                    it.url().endsWith("/graphql") &&
                        it.request().postData()?.contains("query $operation") == true
                }) { page.navigate("${fixture.appUrl}/$path") }
                response.status() shouldBe 200
                val data = fixture.readResponse(response.text())["data"]
                data.fieldNames().asSequence().toSet() shouldBe fields
                if (path != "people") {
                    data["orgTeams"][0]["name"].asText() shouldBe "Available GitHub team"
                    assertThat(page.getByText("Available GitHub team", Page.GetByTextOptions().setExact(true))).isVisible()
                }
                page.waitForLoadState(LoadState.NETWORKIDLE)
                val pageOperations = requests.mapNotNull { request ->
                    Regex("query (GetPeoplePage|GetImportPage|GetProvisioningPage|GetPersons|GetExternalIdentities|PendingOnboardingRequests|GetOrgTeams|GetGitHubTeams|HasTenantPermission)\\b")
                        .find(request.postData().orEmpty())?.groupValues?.get(1)
                }
                pageOperations shouldBe if (path == "provisioning") listOf("HasTenantPermission", operation) else listOf(operation)
                if (path == "people") {
                    // Existing local rows can put our fixture beyond the first page.
                    // Check the initial request count before exercising pagination.
                    var persons = data["persons"]
                    while (persons["edges"].none { it["node"]["displayName"].asText() == fixture.memberName } &&
                        persons["pageInfo"]["hasNextPage"].asBoolean()) {
                        val next = page.waitForResponse({
                            it.url().endsWith("/graphql") && it.request().postData()?.contains("query GetPersons") == true
                        }) {
                            page.getByRole(AriaRole.BUTTON, Page.GetByRoleOptions().setName("Load more people")).click()
                        }
                        persons = fixture.readResponse(next.text())["data"]["persons"]
                    }
                    assertThat(page.getByText(fixture.memberName, Page.GetByTextOptions().setExact(true))).isVisible()
                }
            }
        }
    }

    test("a provider failure leaves registered groups and other discovery results visible") {
        backend.failGitHub()
        fixture.inBrowser { page ->
            page.navigate("${fixture.appUrl}/external-groups")
            assertThat(page.getByRole(AriaRole.ALERT)).containsText("Could not load: GitHub organizations")
            assertThat(page.getByText("Available Discord server", Page.GetByTextOptions().setExact(true))).isVisible()
            assertThat(page.getByText("Available Discord role", Page.GetByTextOptions().setExact(true)).first()).isVisible()
            assertThat(page.getByRole(AriaRole.HEADING, Page.GetByRoleOptions().setName(fixture.roleName).setExact(true))).isVisible()
        }
    }

})
