@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.tenants.core

import com.example.resolvers.*

import com.example.tenants.core.resolverbases.QueryResolvers
import dev.viaduct.persistence.runtime.db.DbClient
import dev.viaduct.persistence.runtime.db.DbLookup
import dev.viaduct.persistence.runtime.db.PgGraphqlFilter
import viaduct.api.resolver.Resolver
import viaduct.api.grts.TenantAsset

@Resolver
class TenantAssetsQueryResolver(
    private val dbClient: DbClient,
) : QueryResolvers.TenantAssets() {
    override suspend fun resolve(ctx: Context): List<TenantAsset> =
        dbClient.lookup(ctx, DbLookup.where(TenantAsset.Reflection) { _: Unit -> PgGraphqlFilter.empty() }, Unit)
}
