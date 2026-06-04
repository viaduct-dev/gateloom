package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.DiscordServerMembership

@Resolver
class CreateDiscordServerMembershipResolver(
    private val viaAccessService: ViaAccessService,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.CreateDiscordServerMembership() {
    override suspend fun resolve(ctx: Context): DiscordServerMembership {
        ctx.requireTenantPermission(authService, "discord", TenantPermission.EDITOR)

        val input = ctx.arguments.input
        val entity = viaAccessService.createDiscordOrgMembership(
            ctx.authenticatedClient,
            input.externalGroupId.internalID,
            input.groupId.internalID,
            "MEMBER"
        )
        return entity.toGrt(ctx)
    }
}
