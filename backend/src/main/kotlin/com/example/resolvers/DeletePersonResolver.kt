package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import viaduct.api.resolver.Resolver
import viaduct.api.grts.VoidPayload

@Resolver
class DeletePersonResolver : MutationResolvers.DeletePerson() {
    override suspend fun resolve(ctx: Context): VoidPayload {
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            require(ctx.isAdmin) { "Admin required" }
            ctx.authenticatedClient.deletePerson(ctx.arguments.personId.internalID)
            return VoidPayload.Builder(ctx).userErrors(errors).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
            return VoidPayload.Builder(ctx).userErrors(errors).build()
        }
    }
}
