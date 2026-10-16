package com.example

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class TenantStorageTest : FunSpec({
    test("policy summaries read shared access rows in core for every provider") {
        val server = WireMockServer(0).also { it.start() }
        val http = HttpClient(CIO)
        try {
            server.stubFor(any(anyUrl()).willReturn(okJson("[]")))
            server.stubFor(get(urlPathEqualTo("/rest/v1/external_group_accesses"))
                .willReturn(okJson("""[{
                  "_uuid_id":"policy", "group_id":"group", "external_group_id":"asset",
                  "permission":"MEMBER", "sync_status":"FAILED",
                  "external_groups":{"id":"asset","_uuid_id":"asset","group_type":"GOOGLE_GROUP",
                    "tenant_name":"google","external_id":"docs@example.test","name":"Docs access",
                    "created_at":"2026-10-16T00:00:00Z"}
                }]""")))
            server.stubFor(get(urlPathEqualTo("/rest/v1/sync_jobs"))
                .willReturn(okJson("""[{"external_group_id":"asset","last_error":"Identity missing"}]""")))
            val client = SupabaseService(server.baseUrl(), "test-key", http).createAuthenticatedClient("caller-jwt", http)
            val rows = client.getPolicySummaryForGroups(listOf("group", "empty"))
            rows.getValue("empty") shouldBe emptyList()
            val policy = rows.getValue("group").single()
            policy.id shouldBe "policy"
            policy.group_type shouldBe "GOOGLE_GROUP"
            policy.group_name shouldBe "Docs access"
            policy.last_error shouldBe "Identity missing"
            client.getPolicySummaryForGroup("group") shouldBe listOf(policy)
            server.verify(2, getRequestedFor(urlPathEqualTo("/rest/v1/external_group_accesses"))
                .withHeader("Accept-Profile", equalTo("core"))
                .withHeader("Authorization", equalTo("Bearer caller-jwt")))
            server.verify(0, getRequestedFor(urlPathMatching("/rest/v1/.*memberships")))
        } finally {
            http.close()
            server.stop()
        }
    }

    test("REST operations select their owning schemas and keep the caller token") {
        val server = WireMockServer(0).also { it.start() }
        val http = HttpClient(CIO)
        try {
            server.stubFor(any(anyUrl()).willReturn(okJson("[]")))
            val client = SupabaseService(server.baseUrl(), "test-key", http).createAuthenticatedClient("caller-jwt", http)
            client.getGroups()
            client.getGitHubTeamMembershipsByGroup("asset")
            client.getAsanaProjectMembershipsByGroup("asset")
            client.getDiscordOrgMembershipsByGroup("asset")
            client.getGoogleOrgMembershipsByGroup("asset")
            for ((table, schema) in mapOf("groups" to "core", "github_team_memberships" to "github",
                "asana_project_memberships" to "asana", "discord_org_memberships" to "discord", "google_org_memberships" to "google")) {
                server.verify(getRequestedFor(urlPathEqualTo("/rest/v1/$table"))
                    .withHeader("Accept-Profile", equalTo(schema))
                    .withHeader("Authorization", equalTo("Bearer caller-jwt")))
            }
            client.updateGoogleMembershipSyncStatus("asset", "HEALTHY")
            server.verify(patchRequestedFor(urlPathEqualTo("/rest/v1/google_org_memberships"))
                .withHeader("Content-Profile", equalTo("google")))
            server.verify(patchRequestedFor(urlPathEqualTo("/rest/v1/external_group_accesses"))
                .withHeader("Content-Profile", equalTo("core")))
        } finally {
            http.close()
            server.stop()
        }
    }

    test("assembled Hibernate mappings retain the defining module's schema") {
        val file = File("build/generated/viaduct-persistence/resources/META-INF/viaduct-persistence.hbm.xml")
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val classes = document.getElementsByTagName("class")
        for (i in 0 until classes.length) {
            val node = classes.item(i)
            val name = node.attributes.getNamedItem("entity-name").nodeValue
            val schema = node.attributes.getNamedItem("schema").nodeValue
            schema shouldBe if (name == "DiscordServerRoleGroup") "discord" else "core"
        }
        for (module in TenantStorage.schemas) {
            File("tenants/$module/src/main/viaduct/pg-persistence.yaml").readText()
                .lineSequence().first() shouldBe "databaseSchema: $module"
        }
    }
})
