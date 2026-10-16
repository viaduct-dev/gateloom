package com.example.sync

import com.example.captureException
import io.ktor.client.HttpClient
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

class GitHubOrgClient(
    private val githubToken: String,
    val orgs: List<String>,
    private val httpClient: HttpClient,
) {
    /** First org, for backwards compatibility. */
    val org: String get() = orgs.first()

    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    data class GitHubUser(
        val id: Long,
        val login: String,
        val name: String? = null,
        val email: String? = null,
    )

    @Serializable
    data class GitHubTeam(
        val id: Long,
        val slug: String,
        val name: String,
        val description: String? = null,
        @kotlinx.serialization.SerialName("members_count") val membersCount: Int = 0,
    )

    @Serializable
    private data class GitHubMemberDetail(
        val id: Long,
        val login: String,
    )

    suspend fun listTeamMembers(teamSlug: String): List<GitHubUser> {
        val members = mutableListOf<GitHubUser>()
        var page = 1
        while (true) {
            val response = httpClient.get("https://api.github.com/orgs/$org/teams/$teamSlug/members") {
                header("Authorization", "Bearer $githubToken")
                header("Accept", "application/vnd.github+json")
                parameter("per_page", "100")
                parameter("page", page)
            }
            val batch = json.decodeFromString<List<GitHubMemberDetail>>(response.bodyAsText())
            if (batch.isEmpty()) break
            members += batch.map { member ->
                val detail = fetchUserDetail(member.login)
                GitHubUser(id = member.id, login = member.login, name = detail.name, email = detail.email)
            }
            if (batch.size < 100) break
            page++
        }
        return members
    }

    suspend fun listOrgTeams(): List<GitHubTeam> {
        val teams = mutableListOf<GitHubTeam>()
        var page = 1
        while (true) {
            val response = httpClient.get("https://api.github.com/orgs/$org/teams") {
                header("Authorization", "Bearer $githubToken")
                header("Accept", "application/vnd.github+json")
                parameter("per_page", "100")
                parameter("page", page)
            }
            val batch = json.decodeFromString<List<GitHubTeam>>(response.bodyAsText())
            if (batch.isEmpty()) break
            teams += batch
            if (batch.size < 100) break
            page++
        }
        return teams
    }

    suspend fun searchMembers(query: String): List<GitHubUser> {
        // GitHub org member search: list all members and filter client-side
        // (GitHub's org member search API requires specific scopes)
        val all = listOrgMembers()
        return if (query.isBlank()) all
        else all.filter { it.login.contains(query, ignoreCase = true) }
    }

    suspend fun listOrgMembers(): List<GitHubUser> = listOrgMembers(org)

    suspend fun listOrgMembers(targetOrg: String): List<GitHubUser> {
        val members = mutableListOf<GitHubUser>()
        var page = 1
        while (true) {
            val response = httpClient.get("https://api.github.com/orgs/$targetOrg/members") {
                header("Authorization", "Bearer $githubToken")
                header("Accept", "application/vnd.github+json")
                parameter("per_page", "100")
                parameter("page", page)
            }
            val batch = json.decodeFromString<List<GitHubMemberDetail>>(response.bodyAsText())
            if (batch.isEmpty()) break
            members += batch.map { member ->
                val detail = fetchUserDetail(member.login)
                GitHubUser(id = member.id, login = member.login, name = detail.name, email = detail.email)
            }
            if (batch.size < 100) break
            page++
        }
        return members
    }

    /** Returns (org, team) pairs across all configured orgs. */
    suspend fun listAllOrgTeams(): List<Pair<String, GitHubTeam>> {
        val result = mutableListOf<Pair<String, GitHubTeam>>()
        for (o in orgs) {
            listOrgTeams(o).forEach { team -> result.add(o to team) }
        }
        return result
    }

    suspend fun listOrgTeams(targetOrg: String): List<GitHubTeam> {
        val teams = mutableListOf<GitHubTeam>()
        var page = 1
        while (true) {
            val response = httpClient.get("https://api.github.com/orgs/$targetOrg/teams") {
                header("Authorization", "Bearer $githubToken")
                header("Accept", "application/vnd.github+json")
                parameter("per_page", "100")
                parameter("page", page)
            }
            val batch = json.decodeFromString<List<GitHubTeam>>(response.bodyAsText())
            if (batch.isEmpty()) break
            teams += batch
            if (batch.size < 100) break
            page++
        }
        return teams
    }

    data class UserDetail(val name: String? = null, val email: String? = null)

    suspend fun fetchUserDetail(login: String): UserDetail {
        val response = httpClient.get("https://api.github.com/users/$login") {
            header("Authorization", "Bearer $githubToken")
            header("Accept", "application/vnd.github+json")
        }
        @Serializable
        data class ApiResponse(val name: String? = null, val email: String? = null)
        return captureException {
            val r = json.decodeFromString<ApiResponse>(response.bodyAsText())
            UserDetail(name = r.name, email = r.email)
        }.getOrDefault(UserDetail())
    }

    companion object {
        fun fromEnv(httpClient: HttpClient): GitHubOrgClient? {
            val token = System.getenv("GITHUB_TOKEN") ?: return null
            // Support comma-separated GITHUB_ORGS; fall back to GITHUB_ORG for backwards compat
            val orgsEnv = System.getenv("GITHUB_ORGS")
            val orgs: List<String> = if (!orgsEnv.isNullOrBlank()) {
                orgsEnv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            } else {
                val singleOrg = System.getenv("GITHUB_ORG") ?: return null
                listOf(singleOrg)
            }
            if (orgs.isEmpty()) return null
            return GitHubOrgClient(token, orgs, httpClient)
        }
    }
}
