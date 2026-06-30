package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.DeleteDiscordServerRoleMembershipPayload

@Resolver
class DeleteDiscordServerRoleMembershipResolver(
    private val platform: DiscordServerRolePlatform,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.DeleteDiscordServerRoleMembership() {
    override suspend fun resolve(ctx: Context): DeleteDiscordServerRoleMembershipPayload {
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            ctx.requireTenantPermission(authService, "discord", TenantPermission.EDITOR)
            platform.deleteMembership(ctx.authenticatedClient, ctx, ctx.arguments.input.membershipId.internalID)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return DeleteDiscordServerRoleMembershipPayload.Builder(ctx).userErrors(errors).build()
    }
}
