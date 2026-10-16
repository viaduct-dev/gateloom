package com.example

import io.ktor.client.request.HttpRequestBuilder
import java.util.Properties

/** Storage placement is server configuration. It never changes caller identity or RLS. */
object TenantStorage {
    val schemas = listOf("core", "github", "asana", "discord", "google", "buffer")
    val tableSchemas: Map<String, String> = Properties().apply {
        requireNotNull(TenantStorage::class.java.getResourceAsStream("/tenant-storage.properties")).use(::load)
    }.entries.associate { (table, schema) -> table.toString() to schema.toString() }

    fun schemaFor(table: String): String = requireNotNull(tableSchemas[table]) {
        "No tenant owns database table '$table'"
    }
}

/** PostgREST selects a schema per operation; public RPCs retain their existing endpoints. */
internal fun HttpRequestBuilder.tenantProfile(table: String) {
    val schema = TenantStorage.schemaFor(table)
    headers.append("Accept-Profile", schema)
    headers.append("Content-Profile", schema)
}
