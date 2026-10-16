package com.example.tenants.core

import com.example.resolvers.*

import com.example.tenants.core.resolverbases.QueryResolvers
import com.example.services.ViaAccessService
import com.example.db.tenantAssetRef
import viaduct.api.resolver.Resolver
import viaduct.api.grts.TenantAsset

@Resolver
class TenantAssetQueryResolver(
    private val viaAccessService: ViaAccessService,
) : QueryResolvers.TenantAsset() {
    override suspend fun resolve(ctx: Context): TenantAsset? {
        val tenantName = ctx.arguments.tenantName
        val entity =
            viaAccessService.getTenantAssetByName(ctx.authenticatedClient, tenantName) ?: return null
        return ctx.tenantAssetRef(entity.id)
    }
}
