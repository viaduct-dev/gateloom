package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.RegisterDiscordServerPayload

@Resolver
class RegisterDiscordServerResolver(
    private val viaAccessService: ViaAccessService,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.RegisterDiscordServer() {
    override suspend fun resolve(ctx: Context): RegisterDiscordServerPayload {
        var discordServer: viaduct.api.grts.DiscordServer? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            ctx.requireTenantPermission(authService, "discord", TenantPermission.EDITOR)

            val input = ctx.arguments.input
            val (group, discord) = viaAccessService.createDiscordOrgGroup(
                ctx.authenticatedClient, input.guildId, input.name
            )
            discordServer = discord.toGrt(ctx, group)
            return RegisterDiscordServerPayload.Builder(ctx).userErrors(errors).discordServer(discordServer).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
            return RegisterDiscordServerPayload.Builder(ctx).userErrors(errors).build()
        }
    }
}
