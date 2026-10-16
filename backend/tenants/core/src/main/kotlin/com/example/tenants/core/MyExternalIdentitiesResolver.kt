@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.tenants.core

import com.example.resolvers.*

import com.example.tenants.core.resolverbases.QueryResolvers
import dev.viaduct.persistence.runtime.db.DbClient
import dev.viaduct.persistence.runtime.db.DbLookup
import dev.viaduct.persistence.runtime.db.PgGraphqlFilter
import viaduct.api.resolver.Resolver
import viaduct.api.grts.ExternalIdentity

@Resolver
class MyExternalIdentitiesResolver(
    private val dbClient: DbClient,
) : QueryResolvers.MyExternalIdentities() {
    override suspend fun resolve(ctx: Context): List<ExternalIdentity> {
        val person = ctx.currentPerson() ?: return emptyList()
        return dbClient.lookup(
            ctx,
            DbLookup.where(ExternalIdentity.Reflection) { personId: String -> PgGraphqlFilter.eq("personId", personId) },
            person.id,
        )
    }
}
