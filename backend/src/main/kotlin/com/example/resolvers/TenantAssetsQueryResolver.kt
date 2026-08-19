package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.subtree.tenantAssetRef
import dev.viaduct.persistence.runtime.SubtreeClient
import viaduct.api.resolver.Resolver
import viaduct.api.grts.TenantAsset

@Resolver
class TenantAssetsQueryResolver(
    private val subtreeClient: SubtreeClient,
) : QueryResolvers.TenantAssets() {
    override suspend fun resolve(ctx: Context): List<TenantAsset> =
        subtreeClient.fetchUuidIds(ctx, "tenantAssetCollection").map(ctx::tenantAssetRef)
}
