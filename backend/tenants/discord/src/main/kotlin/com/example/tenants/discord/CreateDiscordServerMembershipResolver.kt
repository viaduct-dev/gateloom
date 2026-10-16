package com.example.tenants.discord

import com.example.resolvers.*

import com.example.buildUserError
import com.example.tenants.discord.resolverbases.MutationResolvers
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.CreateDiscordServerMembershipPayload

@Resolver
class CreateDiscordServerMembershipResolver(
    private val platform: DiscordPlatform,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.CreateDiscordServerMembership() {
    override suspend fun resolve(ctx: Context): CreateDiscordServerMembershipPayload {
        var discordServerMembership: viaduct.api.grts.DiscordServerMembership? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            platform.requireEditorPermission(ctx, authService)
            val input = ctx.arguments.input
            discordServerMembership = platform.createMembership(
                ctx.authenticatedClient, ctx,
                input.externalGroupId.internalID, input.groupId.internalID, "MEMBER",
            )
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return CreateDiscordServerMembershipPayload.Builder(ctx).userErrors(errors).discordServerMembership(discordServerMembership).build()
    }
}
