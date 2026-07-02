package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.CreateDiscordServerRoleMembershipPayload

@Resolver
class CreateDiscordServerRoleMembershipResolver(
    private val platform: DiscordServerRolePlatform,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.CreateDiscordServerRoleMembership() {
    override suspend fun resolve(ctx: Context): CreateDiscordServerRoleMembershipPayload {
        var discordServerRoleMembership: viaduct.api.grts.DiscordServerRoleMembership? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            ctx.requireTenantPermission(authService, "discord", TenantPermission.EDITOR)
            val input = ctx.arguments.input
            discordServerRoleMembership = platform.createMembership(
                ctx.authenticatedClient, ctx,
                input.externalGroupId.internalID, input.groupId.internalID, "MEMBER"
            )
            return CreateDiscordServerRoleMembershipPayload.Builder(ctx).userErrors(errors).discordServerRoleMembership(discordServerRoleMembership).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
            return CreateDiscordServerRoleMembershipPayload.Builder(ctx).userErrors(errors).build()
        }
    }
}
