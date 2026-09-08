package com.example.sync

import io.ktor.client.HttpClient
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Google Workspace Directory API client using a service account.
 *
 * Env vars (one set per workspace):
 *   GOOGLE_SERVICE_ACCOUNT_JSON_<DOMAIN>  — full service account JSON for that domain
 *   GOOGLE_ADMIN_EMAIL_<DOMAIN>           — the admin email to impersonate (DWD)
 *   GOOGLE_DOMAINS                        — comma-separated list of domains to manage
 *
 * The domain in the env var name uses underscores instead of dots:
 *   GOOGLE_SERVICE_ACCOUNT_JSON_EXAMPLE_COM for example.com
 */
class GoogleWorkspaceClient(
    val domain: String,
    private val serviceAccountJson: String,
    private val adminEmail: String,
    private val httpClient: HttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    data class GoogleUser(
        val id: String,
        val primaryEmail: String,
        val name: GoogleName? = null,
        val suspended: Boolean = false,
    )

    @Serializable
    data class GoogleName(val fullName: String? = null)

    @Serializable
    private data class UsersListResponse(
        val users: List<GoogleUser>? = null,
        val nextPageToken: String? = null,
    )

    private suspend fun getAccessToken(): String {
        // Parse service account JSON
        val sa = json.parseToJsonElement(serviceAccountJson).jsonObject
        val clientEmail = sa["client_email"]!!.jsonPrimitive.content
        val privateKeyPem = sa["private_key"]!!.jsonPrimitive.content

        // Build JWT for service account + DWD
        val now = System.currentTimeMillis() / 1000
        val header = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("""{"alg":"RS256","typ":"JWT"}""".toByteArray())
        val claimSet = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString(
                """{"iss":"$clientEmail","sub":"$adminEmail","scope":"https://www.googleapis.com/auth/admin.directory.user.readonly https://www.googleapis.com/auth/admin.directory.user","aud":"https://oauth2.googleapis.com/token","iat":$now,"exp":${now + 3600}}""".toByteArray()
            )

        val signingInput = "$header.$claimSet"

        // Parse PEM private key
        val pemContent = privateKeyPem
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replace("\\n", "")
            .replace("\n", "")
            .trim()
        val keyBytes = java.util.Base64.getDecoder().decode(pemContent)
        val keySpec = java.security.spec.PKCS8EncodedKeySpec(keyBytes)
        val privateKey = java.security.KeyFactory.getInstance("RSA").generatePrivate(keySpec)
        val sig = java.security.Signature.getInstance("SHA256withRSA")
        sig.initSign(privateKey)
        sig.update(signingInput.toByteArray())
        val signature = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(sig.sign())

        val jwt = "$signingInput.$signature"

        // Exchange JWT for access token
        val response = httpClient.post("https://oauth2.googleapis.com/token") {
            contentType(ContentType.Application.FormUrlEncoded)
            setBody("grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer&assertion=$jwt")
        }
        @Serializable data class TokenResponse(val access_token: String)
        return json.decodeFromString<TokenResponse>(response.bodyAsText()).access_token
    }

    suspend fun listUsers(): List<GoogleUser> {
        val token = getAccessToken()
        val users = mutableListOf<GoogleUser>()
        var pageToken: String? = null
        while (true) {
            val response = httpClient.get("https://admin.googleapis.com/admin/directory/v1/users") {
                header("Authorization", "Bearer $token")
                parameter("domain", domain)
                parameter("maxResults", "500")
                parameter("viewType", "admin_view")
                if (pageToken != null) parameter("pageToken", pageToken)
            }
            val result = json.decodeFromString<UsersListResponse>(response.bodyAsText())
            users += result.users ?: emptyList()
            pageToken = result.nextPageToken ?: break
        }
        return users.filter { !it.suspended }
    }

    /**
     * Google workspace membership is controlled by the workspace itself —
     * adding a user to the org means creating/inviting them which is out of scope.
     * Instead we verify they already exist and mark HEALTHY.
     */
    suspend fun addUser(userEmail: String): Boolean {
        val token = getAccessToken()
        val response = httpClient.get(
            "https://admin.googleapis.com/admin/directory/v1/users/${userEmail.replace("@", "%40")}"
        ) {
            header("Authorization", "Bearer $token")
        }
        return response.status.value == 200
    }

    /** Suspending removes effective access without deleting the account. */
    suspend fun suspendUser(userEmail: String): Boolean {
        val token = getAccessToken()
        httpClient.patch(
            "https://admin.googleapis.com/admin/directory/v1/users/${userEmail.replace("@", "%40")}"
        ) {
            header("Authorization", "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody("""{"suspended":true}""")
        }
        return true
    }

    companion object {
        fun fromEnv(httpClient: HttpClient): List<GoogleWorkspaceClient> {
            val domainsEnv = System.getenv("GOOGLE_DOMAINS") ?: return emptyList()
            val domains = domainsEnv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            return domains.mapNotNull { domain ->
                val envKey = domain.uppercase().replace(".", "_")
                val saJson = System.getenv("GOOGLE_SERVICE_ACCOUNT_JSON_$envKey") ?: return@mapNotNull null
                val adminEmail = System.getenv("GOOGLE_ADMIN_EMAIL_$envKey") ?: return@mapNotNull null
                GoogleWorkspaceClient(domain, saJson, adminEmail, httpClient)
            }
        }
    }
}
