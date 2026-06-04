package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import viaduct.api.resolver.Resolver

@Resolver
class RemoveExternalIdentityResolver : MutationResolvers.RemoveExternalIdentity() {
    override suspend fun resolve(ctx: Context): Boolean {
        require(ctx.isAdmin) { "Admin required" }
        return ctx.authenticatedClient.removeExternalIdentity(ctx.arguments.identityId.internalID)
    }
}
