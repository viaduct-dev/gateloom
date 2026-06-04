package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import viaduct.api.resolver.Resolver
import viaduct.api.grts.ExternalIdentity

@Resolver
class PersonExternalIdentitiesResolver : QueryResolvers.PersonExternalIdentities() {
    override suspend fun resolve(ctx: Context): List<ExternalIdentity> {
        require(ctx.isAdmin) { "Admin required" }
        return ctx.authenticatedClient.getExternalIdentitiesForPerson(ctx.arguments.personId.internalID)
            .map { it.toGrt(ctx) }
    }
}
