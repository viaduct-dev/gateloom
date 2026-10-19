package com.example

/** Historical layout used only by migration and REST fixture setup. Never used by the application. */
internal object HistoricalTenantTables {
    val schemas = listOf("core", "github", "asana", "discord", "google", "buffer")
    val tableSchemas = mapOf(
        "access_requests" to "core",
        "audit_events" to "core",
        "external_group_accesses" to "core",
        "external_groups" to "core",
        "external_identities" to "core",
        "group_members" to "core",
        "groups" to "core",
        "import_requests" to "core",
        "onboarding_requests" to "core",
        "persons" to "core",
        "sync_jobs" to "core",
        "tenant_asset_policies" to "core",
        "tenant_assets" to "core",
        "github_org_groups" to "github",
        "github_org_memberships" to "github",
        "github_team_groups" to "github",
        "github_team_memberships" to "github",
        "asana_project_groups" to "asana",
        "asana_project_memberships" to "asana",
        "discord_org_groups" to "discord",
        "discord_org_memberships" to "discord",
        "discord_server_role_groups" to "discord",
        "discord_server_role_memberships" to "discord",
        "google_org_groups" to "google",
        "google_org_memberships" to "google",
    )
    fun schemaFor(table: String): String = tableSchemas.getValue(table)
}
