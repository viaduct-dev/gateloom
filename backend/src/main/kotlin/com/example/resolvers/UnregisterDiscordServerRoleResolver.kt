package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver

@Resolver
class UnregisterDiscordServerRoleResolver(
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.UnregisterDiscordServerRole() {
    override suspend fun resolve(ctx: Context): Boolean {
        ctx.requireTenantPermission(authService, "discord", TenantPermission.EDITOR)
        val id = ctx.arguments.id.internalID
        ctx.authenticatedClient.deleteExternalGroup(id)
        return true
    }
}
