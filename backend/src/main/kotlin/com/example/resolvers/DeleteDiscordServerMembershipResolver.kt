package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver

@Resolver
class DeleteDiscordServerMembershipResolver(
    private val platform: DiscordPlatform,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.DeleteDiscordServerMembership() {
    override suspend fun resolve(ctx: Context): Boolean {
        platform.requireEditorPermission(ctx, authService)
        return platform.deleteMembership(
            ctx.authenticatedClient, ctx,
            ctx.arguments.input.membershipId.internalID,
        )
    }
}
