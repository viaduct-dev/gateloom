@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import dev.viaduct.persistence.runtime.db.DbClient
import dev.viaduct.persistence.runtime.db.DbRead
import dev.viaduct.persistence.runtime.db.DbRoot
import viaduct.api.grts.GroupCollection
import viaduct.api.resolver.Resolver

@Resolver
class MyGroupsQueryResolver(private val dbClient: DbClient) : QueryResolvers.MyGroups() {
    override suspend fun resolve(ctx: Context): GroupCollection {
        return dbClient.fetchConnection(
            ctx = ctx,
            dbRead = DbRead(DbRoot("groupCollection")),
            selections = ctx.selections(),
        )
    }
}
