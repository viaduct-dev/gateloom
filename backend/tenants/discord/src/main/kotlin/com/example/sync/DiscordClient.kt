package com.example.sync

import io.ktor.client.HttpClient
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

class DiscordClient(
    private val botToken: String,
    private val httpClient: HttpClient,
    private val baseUrl: String = "https://discord.com/api/v10",
) {
    private val json = Json { ignoreUnknownKeys = true }

    private fun HttpRequestBuilder.authHeader() {
        header("Authorization", "Bot $botToken")
    }

    @Serializable
    data class Guild(val id: String, val name: String)

    @Serializable
    data class GuildMember(
        val user: DiscordUser? = null,
        val nick: String? = null,
        val roles: List<String> = emptyList(),
    )

    @Serializable
    data class DiscordUser(val id: String, val username: String, val global_name: String? = null)

    @Serializable
    data class Invite(val code: String, val url: String? = null)

    @Serializable
    data class Role(
        val id: String,
        val name: String,
        val color: Int = 0,
        val position: Int = 0,
        val managed: Boolean = false,
    )

    suspend fun listGuilds(): List<Guild> {
        val response = httpClient.get("$baseUrl/users/@me/guilds") { authHeader() }
        val body = response.bodyAsText()
        if (!body.trimStart().startsWith("[")) {
            throw IllegalStateException("Discord guilds API returned unexpected response (status ${response.status}): $body")
        }
        return json.decodeFromString(body)
    }

    suspend fun listGuildMembers(guildId: String): List<GuildMember> {
        val members = mutableListOf<GuildMember>()
        var after = "0"
        while (true) {
            val response = httpClient.get("$baseUrl/guilds/$guildId/members") {
                authHeader()
                parameter("limit", "1000")
                parameter("after", after)
            }
            val batch = json.decodeFromString<List<GuildMember>>(response.bodyAsText())
            if (batch.isEmpty()) break
            members += batch
            if (batch.size < 1000) break
            after = batch.last().user?.id ?: break
        }
        return members
    }

    suspend fun createInvite(guildId: String): Invite {
        @Serializable data class Channel(val id: String, val type: Int)
        val channelsResponse = httpClient.get("$baseUrl/guilds/$guildId/channels") { authHeader() }
        val channels = json.decodeFromString<List<Channel>>(channelsResponse.bodyAsText())
        val textChannel = channels.firstOrNull { it.type == 0 }
            ?: error("No text channel found in guild $guildId")

        val response = httpClient.post("$baseUrl/channels/${textChannel.id}/invites") {
            authHeader()
            contentType(ContentType.Application.Json)
            setBody("""{"max_age":604800,"max_uses":1,"unique":true}""")
        }
        val invite = json.decodeFromString<Invite>(response.bodyAsText())
        return invite.copy(url = "https://discord.gg/${invite.code}")
    }

    suspend fun listRoles(guildId: String): List<Role> {
        val response = httpClient.get("$baseUrl/guilds/$guildId/roles") { authHeader() }
        return json.decodeFromString(response.bodyAsText())
    }

    suspend fun addRoleToMember(guildId: String, userId: String, roleId: String) {
        httpClient.put("$baseUrl/guilds/$guildId/members/$userId/roles/$roleId") { authHeader() }
    }

    suspend fun removeRoleFromMember(guildId: String, userId: String, roleId: String) {
        httpClient.delete("$baseUrl/guilds/$guildId/members/$userId/roles/$roleId") { authHeader() }
    }

    suspend fun getMember(guildId: String, userId: String): GuildMember? {
        val response = httpClient.get("$baseUrl/guilds/$guildId/members/$userId") { authHeader() }
        if (response.status.value == 404) return null
        return json.decodeFromString(response.bodyAsText())
    }

    suspend fun kickMember(guildId: String, userId: String): Boolean {
        httpClient.delete("$baseUrl/guilds/$guildId/members/$userId") {
            authHeader()
        }
        return true
    }

    companion object {
        fun fromEnv(httpClient: HttpClient): DiscordClient? {
            val token = System.getenv("DISCORD_BOT_TOKEN") ?: return null
            return DiscordClient(token, httpClient)
        }
    }
}
