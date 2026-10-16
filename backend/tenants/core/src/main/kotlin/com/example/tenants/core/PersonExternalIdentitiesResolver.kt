@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.tenants.core

import com.example.resolvers.*

import com.example.tenants.core.resolverbases.QueryResolvers
import dev.viaduct.persistence.runtime.db.DbClient
import dev.viaduct.persistence.runtime.db.DbLookup
import viaduct.api.resolver.Resolver
import viaduct.api.grts.ExternalIdentity

@Resolver
class PersonExternalIdentitiesResolver(
    private val dbClient: DbClient,
) : QueryResolvers.PersonExternalIdentities() {
    override suspend fun resolve(ctx: Context): List<ExternalIdentity> {
        require(ctx.isAdmin) { "Admin required" }
        return dbClient.lookup(ctx, DbLookup.by(ExternalIdentity.Fields.person), ctx.arguments.personId)
    }
}
