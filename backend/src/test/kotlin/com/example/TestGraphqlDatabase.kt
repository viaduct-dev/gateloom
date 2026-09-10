package com.example

import dev.viaduct.persistence.runtime.db.UpstreamGraphqlException
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.http.Url
import io.ktor.http.HttpStatusCode

/** Test-fixture access to the same pg_graphql database boundary used by production code. */
internal suspend fun HttpClient.databaseGet(url: String, block: HttpRequestBuilder.() -> Unit = {}): DatabaseResponse =
    databaseRequest(url, block) { client, table, request -> client.get(table, request) }

internal suspend fun HttpClient.databasePost(url: String, block: HttpRequestBuilder.() -> Unit = {}): DatabaseResponse =
    databaseRequest(url, block) { client, table, request -> client.post(table, request) }

internal suspend fun HttpClient.databasePatch(url: String, block: HttpRequestBuilder.() -> Unit = {}): DatabaseResponse =
    databaseRequest(url, block) { client, table, request -> client.patch(table, request) }

internal suspend fun HttpClient.databaseDelete(url: String, block: HttpRequestBuilder.() -> Unit = {}): DatabaseResponse =
    databaseRequest(url, block) { client, table, request -> client.delete(table, request) }

private suspend fun HttpClient.databaseRequest(
    url: String,
    block: HttpRequestBuilder.() -> Unit,
    operation: suspend (PgGraphqlDatabase, String, HttpRequestBuilder.() -> Unit) -> DatabaseResponse,
): DatabaseResponse {
    val parsed = Url(url)
    val marker = "/database/"
    val markerIndex = parsed.encodedPath.indexOf(marker)
    require(markerIndex >= 0) { "Expected a $marker test URL: $url" }
    val baseUrl = url.substringBefore(marker)
    val table = parsed.encodedPath.substring(markerIndex + marker.length)
    val serviceRoleKey = System.getenv("SUPABASE_SERVICE_ROLE_KEY") ?: error("SUPABASE_SERVICE_ROLE_KEY is required")
    val serviceRoleJwt = System.getenv("SUPABASE_SERVICE_ROLE_JWT") ?: serviceRoleKey
    val database = PgGraphqlDatabase(this, baseUrl, serviceRoleJwt, serviceRoleKey)
    return try {
        operation(database, table) {
            parsed.parameters.entries().forEach { (name, values) -> values.forEach { this.url.parameters.append(name, it) } }
            block()
        }
    } catch (error: UpstreamGraphqlException) {
        val status = if (error.errors.any { it.message.contains("duplicate key value") }) {
            HttpStatusCode.Conflict
        } else {
            HttpStatusCode.BadRequest
        }
        DatabaseResponse(status, error.errors.joinToString { it.message })
    }
}
