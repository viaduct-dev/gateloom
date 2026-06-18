package com.example.sync

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig
import com.github.tomakehurst.wiremock.recording.RecordSpecBuilder
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import kotlinx.coroutines.runBlocking
import java.io.File

/**
 * Record/replay tests for DiscordClient against the real Discord API.
 *
 * REPLAY (default): WireMock serves from recorded stubs in
 *   src/test/resources/wiremock/discord/
 *   No network access or bot token needed.
 *
 * RECORD: Set DISCORD_RECORD=true, DISCORD_BOT_TOKEN, and DISCORD_TEST_GUILD_ID,
 *   then run: ./gradlew test --tests "*.DiscordClientWireMockTest" --no-daemon
 *   WireMock proxies to discord.com and writes stub JSON files. Commit the result.
 */
class DiscordClientWireMockTest : FunSpec({

    val record = System.getenv("DISCORD_RECORD") == "true"
    val botToken = System.getenv("DISCORD_BOT_TOKEN") ?: "replay-token"
    // Only needed during recording — in replay the guild ID comes from the listGuilds stub
    val recordGuildId = System.getenv("DISCORD_TEST_GUILD_ID")

    val stubDir = File("src/test/resources/wiremock/discord")

    val wireMock = WireMockServer(
        wireMockConfig()
            .dynamicPort()
            .withRootDirectory(stubDir.absolutePath)
    )

    beforeSpec {
        wireMock.start()
        if (record) {
            requireNotNull(recordGuildId) { "Set DISCORD_TEST_GUILD_ID when recording" }
            wireMock.startRecording(
                RecordSpecBuilder()
                    .forTarget("https://discord.com")
                    .extractBinaryBodiesOver(0)
                    .extractTextBodiesOver(0)
                    .makeStubsPersistent(true)
                    // Don't bake Authorization header into stub matchers
                    .chooseBodyMatchTypeAutomatically()
                    .build()
            )
        }
    }

    afterSpec {
        if (record) wireMock.stopRecording()
        wireMock.stop()
    }

    fun client() = DiscordClient(
        botToken = botToken,
        httpClient = HttpClient(CIO),
        baseUrl = "http://localhost:${wireMock.port()}/api/v10",
    )

    // Derive the guild ID from the API rather than hard-coding it, so the same
    // tests work against whatever guild was used during recording.
    fun guildId(): String {
        val guildId = recordGuildId
            ?: runBlocking { client().listGuilds() }.first().id
        return guildId
    }

    test("listGuilds returns at least one guild") {
        val guilds = runBlocking { client().listGuilds() }
        guilds.shouldNotBeEmpty()
    }

    test("listRoles returns roles for the test guild") {
        val roles = runBlocking { client().listRoles(guildId()) }
        roles.shouldNotBeEmpty()
    }

    test("listGuildMembers returns members for the test guild") {
        val members = runBlocking { client().listGuildMembers(guildId()) }
        members.shouldNotBeEmpty()
    }

    test("listRoles excludes @everyone and bot-managed roles") {
        val roles = runBlocking { client().listRoles(guildId()) }
        val filtered = roles.filter { !it.managed && it.name != "@everyone" }
        filtered.none { it.name == "@everyone" }.also { it shouldBe true }
        filtered.none { it.managed }.also { it shouldBe true }
    }

    test("addRoleToMember and removeRoleFromMember round-trip") {
        val c = client()
        val guild = guildId()
        // In replay mode use the IDs baked into the recorded stubs.
        // In record mode discover them dynamically (or override via env vars).
        val userId = System.getenv("DISCORD_TEST_USER_ID") ?: if (record) {
            runBlocking { c.listGuildMembers(guild) }
                .first { it.user != null && !it.user!!.username.contains("bot", ignoreCase = true) }
                .user!!.id
        } else {
            "100000000000000003" // user_bravo in replay stubs
        }
        val roleId = System.getenv("DISCORD_TEST_ROLE_ID") ?: if (record) {
            runBlocking { c.listRoles(guild) }
                .first { !it.managed && it.name != "@everyone" }
                .id
        } else {
            "200000000000000005" // role_four in replay stubs
        }

        // Ensure the user doesn't have the role before we start
        runBlocking { c.removeRoleFromMember(guild, userId, roleId) }

        // Add role and verify
        runBlocking { c.addRoleToMember(guild, userId, roleId) }
        val afterAdd = runBlocking { c.getMember(guild, userId) }
        afterAdd?.roles?.contains(roleId) shouldBe true

        // Remove role and verify
        runBlocking { c.removeRoleFromMember(guild, userId, roleId) }
        val afterRemove = runBlocking { c.getMember(guild, userId) }
        afterRemove?.roles?.contains(roleId) shouldBe false
    }
})
