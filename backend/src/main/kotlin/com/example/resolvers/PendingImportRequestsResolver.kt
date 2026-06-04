package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.grts.ImportRequest
import viaduct.api.resolver.Resolver

@Resolver
class PendingImportRequestsResolver(
    private val authService: ViaAccessAuthorizationService,
) : QueryResolvers.PendingImportRequests() {
    override suspend fun resolve(ctx: Context): List<ImportRequest> {
        val tenantName = ctx.arguments.tenantName
        ctx.requireTenantPermission(authService, tenantName, TenantPermission.EDITOR)
        return ctx.authenticatedClient.getPendingImportRequests(tenantName).map { it.toGrt(ctx) }
    }
}
