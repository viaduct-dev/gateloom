package com.example

import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header

/** Historical REST fixture setup; the application uses module-owned pg-persistence records. */
internal fun HttpRequestBuilder.tenantTableProfile(table: String) {
    val schema = HistoricalTenantTables.schemaFor(table)
    header("Accept-Profile", schema)
    header("Content-Profile", schema)
}
