package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.DiscordServer

@Resolver
class RegisterDiscordServerResolver(
    private val viaAccessService: ViaAccessService,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.RegisterDiscordServer() {
    override suspend fun resolve(ctx: Context): DiscordServer {
        ctx.requireTenantPermission(authService, "discord", TenantPermission.EDITOR)

        val input = ctx.arguments.input
        val (group, discord) = viaAccessService.createDiscordOrgGroup(
            ctx.authenticatedClient, input.guildId, input.name
        )
        return discord.toGrt(ctx, group)
    }
}
