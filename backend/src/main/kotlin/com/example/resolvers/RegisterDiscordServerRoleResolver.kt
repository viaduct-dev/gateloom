package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.DiscordServerRole

@Resolver
class RegisterDiscordServerRoleResolver(
    private val viaAccessService: ViaAccessService,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.RegisterDiscordServerRole() {
    override suspend fun resolve(ctx: Context): DiscordServerRole {
        ctx.requireTenantPermission(authService, "discord", TenantPermission.EDITOR)
        val input = ctx.arguments.input
        val serverId = input.serverId.internalID
        val (group, role) = viaAccessService.createDiscordServerRoleGroup(
            ctx.authenticatedClient, serverId, input.roleId, input.name
        )
        return role.toGrt(ctx, group)
    }
}
