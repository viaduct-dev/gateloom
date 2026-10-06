package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.db.importRequestRef
import dev.viaduct.persistence.runtime.db.PgGraphqlFilter
import viaduct.api.grts.ImportRequest
import viaduct.api.resolver.Resolver

@Resolver
class PendingImportRequestsResolver(
    private val authService: ViaAccessAuthorizationService,
) : QueryResolvers.PendingImportRequests() {
    override suspend fun resolve(ctx: Context): List<ImportRequest> {
        val tenantName = ctx.arguments.tenantName
        ctx.requireTenantPermission(authService, tenantName, TenantPermission.EDITOR)
        return ctx.authenticatedClient.selectNodeIds(
            type = "ImportRequest",
            filter = PgGraphqlFilter.allOf(PgGraphqlFilter.eq("tenantName", tenantName), PgGraphqlFilter.eq("status", "PENDING")),
        ).map(ctx::importRequestRef)
    }
}
