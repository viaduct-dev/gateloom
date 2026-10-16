@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.tenants.core

import com.example.resolvers.*
import com.example.tenants.core.resolverbases.QueryResolvers
import dev.viaduct.persistence.runtime.db.DbClient
import dev.viaduct.persistence.runtime.db.DbRead
import dev.viaduct.persistence.runtime.db.DbRoot
import viaduct.api.grts.PersonCollection
import viaduct.api.resolver.Resolver

@Resolver
class PersonsQueryResolver(
    private val dbClient: DbClient,
) : QueryResolvers.Persons() {
    override suspend fun resolve(ctx: Context): PersonCollection {
        require(ctx.isAdmin) { "Admin required" }
        return dbClient.fetchConnection(ctx, DbRead(DbRoot("personCollection")), ctx.selections())
    }
}
