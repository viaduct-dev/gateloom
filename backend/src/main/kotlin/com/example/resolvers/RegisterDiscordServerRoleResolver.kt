package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.RegisterDiscordServerRolePayload

@Resolver
class RegisterDiscordServerRoleResolver(
    private val viaAccessService: ViaAccessService,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.RegisterDiscordServerRole() {
    override suspend fun resolve(ctx: Context): RegisterDiscordServerRolePayload {
        var discordServerRole: viaduct.api.grts.DiscordServerRole? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            ctx.requireTenantPermission(authService, "discord", TenantPermission.EDITOR)
            val input = ctx.arguments.input
            val serverId = input.serverId.internalID
            val (group, role) = viaAccessService.createDiscordServerRoleGroup(
                ctx.authenticatedClient, serverId, input.roleId, input.name
            )
            discordServerRole = role.toGrt(ctx, group)
            return RegisterDiscordServerRolePayload.Builder(ctx).userErrors(errors).discordServerRole(discordServerRole).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
            return RegisterDiscordServerRolePayload.Builder(ctx).userErrors(errors).build()
        }
    }
}
