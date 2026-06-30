package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import viaduct.api.resolver.Resolver
import viaduct.api.grts.UpdatePersonPayload

@Resolver
class UpdatePersonResolver : MutationResolvers.UpdatePerson() {
    override suspend fun resolve(ctx: Context): UpdatePersonPayload {
        var person: viaduct.api.grts.Person? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            require(ctx.isAdmin) { "Admin required" }
            val input = ctx.arguments.input
            val entity = ctx.authenticatedClient.updatePerson(input.personId.internalID, input.displayName, input.email)
            person = entity.toGrt(ctx)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return UpdatePersonPayload.Builder(ctx).userErrors(errors).person(person).build()
    }
}
