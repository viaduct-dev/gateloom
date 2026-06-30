package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import viaduct.api.resolver.Resolver
import viaduct.api.grts.CreatePersonPayload

@Resolver
class CreatePersonResolver : MutationResolvers.CreatePerson() {
    override suspend fun resolve(ctx: Context): CreatePersonPayload {
        var person: viaduct.api.grts.Person? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            require(ctx.isAdmin) { "Admin required" }
            val input = ctx.arguments.input
            val entity = ctx.authenticatedClient.createPerson(input.displayName, input.email)
            person = entity.toGrt(ctx)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return CreatePersonPayload.Builder(ctx).userErrors(errors).person(person).build()
    }
}
