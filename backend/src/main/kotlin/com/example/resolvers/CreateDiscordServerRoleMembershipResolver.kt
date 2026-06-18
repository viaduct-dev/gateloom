package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.DiscordServerRoleMembership

@Resolver
class CreateDiscordServerRoleMembershipResolver(
    private val platform: DiscordServerRolePlatform,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.CreateDiscordServerRoleMembership() {
    override suspend fun resolve(ctx: Context): DiscordServerRoleMembership {
        ctx.requireTenantPermission(authService, "discord", TenantPermission.EDITOR)
        val input = ctx.arguments.input
        return platform.createMembership(
            ctx.authenticatedClient, ctx,
            input.externalGroupId.internalID, input.groupId.internalID, "MEMBER"
        )
    }
}
