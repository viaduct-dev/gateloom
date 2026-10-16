@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.tenants.core

import com.example.resolvers.*
import com.example.tenants.core.resolverbases.QueryResolvers
import dev.viaduct.persistence.runtime.db.DbClient
import dev.viaduct.persistence.runtime.db.DbRead
import dev.viaduct.persistence.runtime.db.DbRoot
import viaduct.api.grts.GroupCollection
import viaduct.api.resolver.Resolver

@Resolver
class GroupsQueryResolver(
    private val dbClient: DbClient,
) : QueryResolvers.Groups() {
    override suspend fun resolve(ctx: Context): GroupCollection {
        return dbClient.fetchConnection(ctx, DbRead(DbRoot("groupCollection")), ctx.selections())
    }
}
