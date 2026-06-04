package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.ExternalIdentity

@Resolver
class SetIdentityResolver(
    private val viaAccessService: ViaAccessService,
) : MutationResolvers.SetIdentity() {
    override suspend fun resolve(ctx: Context): ExternalIdentity {
        require(ctx.isAdmin) { "Admin required" }
        val input = ctx.arguments.input
        val entity = viaAccessService.upsertExternalIdentity(
            ctx.authenticatedClient,
            personId = input.personId.internalID,
            provider = input.provider,
            externalUserId = input.externalUserId,
            externalUsername = input.externalUsername,
            verified = true
        )
        return entity.toGrt(ctx)
    }
}
