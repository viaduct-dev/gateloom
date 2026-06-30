package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import viaduct.api.resolver.Resolver
import viaduct.api.grts.RemoveExternalIdentityPayload

@Resolver
class RemoveExternalIdentityResolver : MutationResolvers.RemoveExternalIdentity() {
    override suspend fun resolve(ctx: Context): RemoveExternalIdentityPayload {
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            require(ctx.isAdmin) { "Admin required" }
            ctx.authenticatedClient.removeExternalIdentity(ctx.arguments.identityId.internalID)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return RemoveExternalIdentityPayload.Builder(ctx).userErrors(errors).build()
    }
}
