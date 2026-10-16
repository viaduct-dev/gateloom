package com.example

import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header

/** Use the same table ownership configuration as the application in REST fixtures. */
internal fun HttpRequestBuilder.tenantTableProfile(table: String) {
    val schema = TenantStorage.schemaFor(table)
    header("Accept-Profile", schema)
    header("Content-Profile", schema)
}
