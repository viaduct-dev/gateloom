package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GoogleWorkspaceMembership

@Resolver
class CreateGoogleWorkspaceMembershipResolver(
    private val viaAccessService: ViaAccessService,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.CreateGoogleWorkspaceMembership() {
    override suspend fun resolve(ctx: Context): GoogleWorkspaceMembership {
        ctx.requireTenantPermission(authService, "google", TenantPermission.EDITOR)

        val input = ctx.arguments.input
        val entity = viaAccessService.createGoogleOrgMembership(
            ctx.authenticatedClient,
            input.externalGroupId.internalID,
            input.groupId.internalID,
            "MEMBER"
        )
        return entity.toGrt(ctx)
    }
}
