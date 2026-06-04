package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver

@Resolver
class HasTenantPermissionResolver(
    private val authService: ViaAccessAuthorizationService,
) : QueryResolvers.HasTenantPermission() {
    override suspend fun resolve(ctx: Context): Boolean {
        val required = TenantPermission.valueOf(ctx.arguments.permission.name)
        return runCatching {
            ctx.requireTenantPermission(authService, ctx.arguments.tenantName, required)
            true
        }.getOrElse { false }
    }
}
