package com.example.sync

import io.ktor.client.HttpClient
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

class BufferClient(
    private val accessToken: String,
    private val httpClient: HttpClient,
    private val baseUrl: String = "https://api.bufferapp.com/1",
) {
    private val json = Json { ignoreUnknownKeys = true }

    private fun HttpRequestBuilder.authHeader() {
        header("Authorization", "Bearer $accessToken")
    }

    @Serializable
    data class Profile(
        val id: String,
        val service: String,
        @SerialName("formatted_username") val formattedUsername: String,
    )

    @Serializable
    data class Update(
        val id: String,
        val text: String,
        val status: String,
        @SerialName("scheduled_at") val scheduledAt: Long? = null,
        @SerialName("created_at") val createdAt: Long = 0,
        @SerialName("profile_id") val profileId: String = "",
        @SerialName("via") val via: String? = null,
    )

    @Serializable
    private data class UpdatesResponse(
        val updates: List<Update> = emptyList(),
        val total: Int = 0,
    )

    suspend fun listProfiles(): List<Profile> {
        val response = httpClient.get("$baseUrl/profiles.json") { authHeader() }
        return json.decodeFromString(response.bodyAsText())
    }

    suspend fun listPendingUpdates(profileId: String): List<Update> {
        val response = httpClient.get("$baseUrl/profiles/$profileId/updates/pending.json") {
            authHeader()
            parameter("count", 100)
        }
        return json.decodeFromString<UpdatesResponse>(response.bodyAsText()).updates
    }

    suspend fun listSentUpdates(profileId: String): List<Update> {
        val response = httpClient.get("$baseUrl/profiles/$profileId/updates/sent.json") {
            authHeader()
            parameter("count", 20)
        }
        return json.decodeFromString<UpdatesResponse>(response.bodyAsText()).updates
    }

    companion object {
        fun fromEnv(httpClient: HttpClient): BufferClient? {
            val token = System.getenv("BUFFER_ACCESS_TOKEN") ?: return null
            return BufferClient(token, httpClient)
        }
    }
}
