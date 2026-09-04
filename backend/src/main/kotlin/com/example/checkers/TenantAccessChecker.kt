package com.example.checkers

import com.example.services.ViaAccessService
import viaduct.engine.api.ViaductSchema
import viaduct.engine.api.spi.CheckerExecutor
import viaduct.engine.api.spi.CheckerExecutorFactory

private val GITHUB_TYPES = setOf(
    "GitHubTeam", "GitHubOrg", "GitHubTeamMembership", "GitHubOrgMembership",
    "ProviderUser", "IdentityImportSummary",
)

private val ASANA_TYPES = setOf(
    "AsanaProject", "AsanaProjectMembership",
    "AsanaProviderUser", "AsanaIdentityImportSummary",
)

private val TYPE_TO_TENANT: Map<String, String> =
    GITHUB_TYPES.associateWith { "github" } + ASANA_TYPES.associateWith { "asana" }

/**
 * Enforces that the requesting user has a TenantAssetPolicy granting them access
 * to the given tenant (github or asana) before resolving any type in that tenant.
 *
 * Registered per-type for every github/asana type. isAdmin bypasses the check.
 *
 * The checker mechanism itself (TenantAccessCheckerExecutor) lives in tenants:db; this file
 * keeps the github/asana type data and factory registration until those tenants are split out.
 */
class TenantAccessCheckerExecutorFactory(
    private val viaAccessService: ViaAccessService,
) : CheckerExecutorFactory {

    override fun checkerExecutorForField(
        schema: ViaductSchema,
        typeName: String,
        fieldName: String,
    ): CheckerExecutor? = null

    override fun checkerExecutorForType(
        schema: ViaductSchema,
        typeName: String,
    ): CheckerExecutor? {
        val tenant = TYPE_TO_TENANT[typeName] ?: return null
        return TenantAccessCheckerExecutor(tenant, viaAccessService)
    }
}
