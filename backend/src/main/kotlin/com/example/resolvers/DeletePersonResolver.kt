package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import viaduct.api.resolver.Resolver

@Resolver
class DeletePersonResolver : MutationResolvers.DeletePerson() {
    override suspend fun resolve(ctx: Context): Boolean {
        require(ctx.isAdmin) { "Admin required" }
        return ctx.authenticatedClient.deletePerson(ctx.arguments.personId.internalID)
    }
}
