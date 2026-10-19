package com.example

import com.example.persistence.ModulePersistence
import com.example.persistence.StorageModule
import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.*
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import kotlinx.serialization.json.*
import java.io.File
import java.util.ServiceLoader
import javax.xml.parsers.DocumentBuilderFactory

class TenantStorageTest : FunSpec({
    fun collection(field: String, nodes: String = "", hasNext: Boolean = false, cursor: String = "end") =
        """{"data":{"$field":{"edges":[$nodes],"pageInfo":{"hasNextPage":$hasNext,"endCursor":"$cursor"}}}}"""

    test("all module records use the GraphQL transport and preserve caller identity") {
        val server = WireMockServer(0).also { it.start() }
        val http = HttpClient(CIO)
        try {
            for (field in listOf("groupCollection", "gitHubTeamMembershipCollection", "asanaProjectMembershipCollection",
                "discordOrgMembershipCollection", "googleOrgMembershipCollection")) {
                server.stubFor(post(urlEqualTo("/rest/v1/rpc/gateloom_graphql"))
                    .withRequestBody(matchingJsonPath("$.query", containing("$field(")))
                    .willReturn(okJson(collection(field))))
            }
            val client = SupabaseService(server.baseUrl(), "test-key", http).createAuthenticatedClient("caller-jwt", http)
            client.getGroups() shouldBe emptyList()
            client.getGitHubTeamMembershipsByGroup("asset") shouldBe emptyList()
            client.getAsanaProjectMembershipsByGroup("asset") shouldBe emptyList()
            client.getDiscordOrgMembershipsByGroup("asset") shouldBe emptyList()
            client.getGoogleOrgMembershipsByGroup("asset") shouldBe emptyList()
            server.verify(5, postRequestedFor(urlEqualTo("/rest/v1/rpc/gateloom_graphql"))
                .withHeader("Authorization", equalTo("Bearer caller-jwt"))
                .withHeader("apikey", equalTo("test-key"))
                .withoutHeader("Accept-Profile").withoutHeader("Content-Profile"))
            server.allServeEvents.all { it.request.method.value() == "POST" && it.request.url == "/rest/v1/rpc/gateloom_graphql" } shouldBe true
        } finally { http.close(); server.stop() }
    }

    test("record reads follow all pages and encode filter values as variables") {
        val server = WireMockServer(0).also { it.start() }
        val http = HttpClient(CIO)
        try {
            server.stubFor(post(anyUrl()).atPriority(2).willReturn(okJson(
                collection("groupCollection", """{"node":{"_uuid_id":"first"}}""", true, "next"))))
            server.stubFor(post(anyUrl()).atPriority(1)
                .withRequestBody(matchingJsonPath("$.variables.after", equalTo("next")))
                .willReturn(okJson(collection("groupCollection", """{"node":{"_uuid_id":"second"}}"""))))
            val persistence = ModulePersistence(http, server.baseUrl(), "caller-jwt", "key")
            val specialName = "a name with \"quotes\", commas, and \\slashes"
            persistence.select("Group") { fields("_uuid_id"); eq("name", specialName) }.size shouldBe 2
            server.verify(2, postRequestedFor(anyUrl())
                .withRequestBody(matchingJsonPath("$.variables.filter.name.eq", equalTo(specialName))))
        } finally { http.close(); server.stop() }
    }

    test("GraphQL database errors are surfaced and opaque service keys use apikey only") {
        val server = WireMockServer(0).also { it.start() }
        val http = HttpClient(CIO)
        try {
            server.stubFor(post(anyUrl()).willReturn(okJson("""{"data":null,"errors":[{"message":"permission denied"}]}""")))
            val persistence = ModulePersistence(http, server.baseUrl(), "sb_secret_test", "sb_secret_test")
            shouldThrow<Exception> { persistence.select("Group") }
            server.verify(postRequestedFor(anyUrl()).withHeader("apikey", equalTo("sb_secret_test")).withoutHeader("Authorization"))
        } finally { http.close(); server.stop() }
    }

    test("each persistence record has exactly one module owner") {
        val modules = ServiceLoader.load(StorageModule::class.java).toList()
        modules.size shouldBe 5
        val names = modules.flatMap { it.models }.map { it.name }
        names.size shouldBe 25
        names.distinct().size shouldBe 25
        File("support/src/main/resources/tenant-storage.properties").exists() shouldBe false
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
        for (module in HistoricalTenantTables.schemas) {
            File("tenants/$module/src/main/viaduct/pg-persistence.yaml").readText()
                .lineSequence().first() shouldBe "databaseSchema: $module"
        }
    }
})
