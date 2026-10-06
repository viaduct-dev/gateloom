package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.db.tenantAssetRef
import viaduct.api.resolver.Resolver
import viaduct.api.grts.TenantAsset

@Resolver
class TenantAssetsQueryResolver : QueryResolvers.TenantAssets() {
    override suspend fun resolve(ctx: Context): List<TenantAsset> =
        ctx.authenticatedClient.selectNodeIds("TenantAsset").map(ctx::tenantAssetRef)
}
