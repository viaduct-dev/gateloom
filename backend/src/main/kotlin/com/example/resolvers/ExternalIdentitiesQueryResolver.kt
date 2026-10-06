@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import dev.viaduct.persistence.runtime.db.DbClient
import dev.viaduct.persistence.runtime.db.DbRead
import dev.viaduct.persistence.runtime.db.DbRoot
import viaduct.api.grts.ExternalIdentityCollection
import viaduct.api.resolver.Resolver

@Resolver
class ExternalIdentitiesQueryResolver(private val dbClient: DbClient) : QueryResolvers.ExternalIdentities() {
    override suspend fun resolve(ctx: Context): ExternalIdentityCollection {
        require(ctx.isAdmin) { "Admin required" }
        return dbClient.fetchConnection(
            ctx = ctx,
            dbRead = DbRead(DbRoot("externalIdentityCollection")),
            selections = ctx.selections(),
        )
    }
}
