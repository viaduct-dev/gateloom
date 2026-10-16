package com.example.tenants.core

import com.example.resolvers.*

import com.example.tenants.core.resolverbases.QueryResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.TenantAssetSummary

@Resolver
class AssetsByTenantResolver(
    private val authService: ViaAccessAuthorizationService,
) : QueryResolvers.ExternalGroupsByTenant() {
    override suspend fun resolve(ctx: Context): List<TenantAssetSummary> {
        val tenantName = ctx.arguments.tenantName
        ctx.requireTenantPermission(authService, tenantName, TenantPermission.EDITOR)

        return ctx.authenticatedClient.getExternalGroups(tenantName).map { group ->
            TenantAssetSummary.Builder(ctx)
                .id(group.id)
                .tenantName(group.tenant_name)
                .groupType(group.group_type)
                .name(group.name)
                .externalId(group.external_id)
                .requestable(group.requestable)
                .build()
        }
    }
}
