package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.db.tenantAssetRef
import dev.viaduct.persistence.runtime.db.DbClient
import viaduct.api.resolver.Resolver
import viaduct.api.grts.TenantAsset

@Resolver
class TenantAssetsQueryResolver(
    private val dbClient: DbClient,
) : QueryResolvers.TenantAssets() {
    override suspend fun resolve(ctx: Context): List<TenantAsset> =
        dbClient.fetchUuidIds(ctx, "tenantAssetCollection").map(ctx::tenantAssetRef)
}
