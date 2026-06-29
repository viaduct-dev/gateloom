package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.DiscordServerMembership

@Resolver
class CreateDiscordServerMembershipResolver(
    private val platform: DiscordPlatform,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.CreateDiscordServerMembership() {
    override suspend fun resolve(ctx: Context): DiscordServerMembership {
        platform.requireEditorPermission(ctx, authService)
        val input = ctx.arguments.input
        return platform.createMembership(
            ctx.authenticatedClient, ctx,
            input.externalGroupId.internalID, input.groupId.internalID, "MEMBER",
        )
    }
}
