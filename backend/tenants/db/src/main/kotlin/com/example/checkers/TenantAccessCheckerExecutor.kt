package com.example.checkers

import com.example.config.RequestContext
import com.example.services.ViaAccessService
import viaduct.engine.api.CheckerResult
import viaduct.engine.api.CheckerResultContext
import viaduct.engine.api.EngineExecutionContext
import viaduct.engine.api.EngineObjectData
import viaduct.engine.api.RequiredSelectionSet
import viaduct.engine.api.spi.CheckerExecutor

/**
 * Enforces that the requesting user has a TenantAssetPolicy granting them access
 * to the given tenant before resolving any type in that tenant.
 *
 * The mechanism lives here in tenants:db (it takes a [ViaAccessService]); the per-tenant
 * type-to-tenant data and factory registration live in the app project's
 * checkers/TenantAccessChecker.kt until those tenants (github, asana) are split out.
 */
class TenantAccessCheckerExecutor(
    private val tenantName: String,
    private val viaAccessService: ViaAccessService,
) : CheckerExecutor {

    override val requiredSelectionSets: Map<String, RequiredSelectionSet?> = emptyMap()

    override suspend fun execute(
        arguments: Map<String, Any?>,
        objectDataMap: Map<String, EngineObjectData.Sync>,
        context: EngineExecutionContext,
        checkerType: CheckerExecutor.CheckerType,
    ): CheckerResult {
        val requestContext = context.requestContext as? RequestContext
            ?: return TenantAccessError("No request context available")

        if (requestContext.graphQLContext.isAdmin) return CheckerResult.Success

        val userId = requestContext.graphQLContext.userId
        val hasAccess = requestContext.authenticatedClient.userHasTenantAccess(userId, tenantName)

        return if (hasAccess) CheckerResult.Success
        else TenantAccessError("User does not have access to the $tenantName tenant")
    }
}

class TenantAccessError(message: String) : CheckerResult.Error {
    override val error: Exception = Exception(message)
    override fun isErrorForResolver(ctx: CheckerResultContext): Boolean = true
    override fun combine(fieldResult: CheckerResult.Error): CheckerResult.Error = this
}
