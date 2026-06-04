package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import viaduct.api.resolver.Resolver
import viaduct.api.grts.Person

@Resolver
class CreatePersonResolver : MutationResolvers.CreatePerson() {
    override suspend fun resolve(ctx: Context): Person {
        require(ctx.isAdmin) { "Admin required" }
        val input = ctx.arguments.input
        val entity = ctx.authenticatedClient.createPerson(input.displayName, input.email)
        return entity.toGrt(ctx)
    }
}
