@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.db.externalIdentityRef
import dev.viaduct.persistence.runtime.db.PgGraphqlFilter
import viaduct.api.resolver.Resolver
import viaduct.api.grts.ExternalIdentity

@Resolver
class MyExternalIdentitiesResolver : QueryResolvers.MyExternalIdentities() {
    override suspend fun resolve(ctx: Context): List<ExternalIdentity> {
        val person = ctx.currentPerson() ?: return emptyList()
        return ctx.authenticatedClient.selectNodeIds(
            type = "ExternalIdentity",
            filter = PgGraphqlFilter.eq("personId", person.id),
        ).map(ctx::externalIdentityRef)
    }
}
