package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GoogleWorkspaceMembership

@Resolver
class CreateGoogleWorkspaceMembershipResolver(
    private val platform: GooglePlatform,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.CreateGoogleWorkspaceMembership() {
    override suspend fun resolve(ctx: Context): GoogleWorkspaceMembership {
        platform.requireEditorPermission(ctx, authService)
        val input = ctx.arguments.input
        return platform.createMembership(
            ctx.authenticatedClient, ctx,
            input.externalGroupId.internalID, input.groupId.internalID, "MEMBER",
        )
    }
}
