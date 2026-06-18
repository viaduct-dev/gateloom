package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver

@Resolver
class DeleteDiscordServerRoleMembershipResolver(
    private val platform: DiscordServerRolePlatform,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.DeleteDiscordServerRoleMembership() {
    override suspend fun resolve(ctx: Context): Boolean {
        ctx.requireTenantPermission(authService, "discord", TenantPermission.EDITOR)
        return platform.deleteMembership(ctx.authenticatedClient, ctx, ctx.arguments.input.membershipId.internalID)
    }
}
