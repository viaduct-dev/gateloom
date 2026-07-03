package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.CreateGoogleWorkspaceMembershipPayload

@Resolver
class CreateGoogleWorkspaceMembershipResolver(
    private val platform: GooglePlatform,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.CreateGoogleWorkspaceMembership() {
    override suspend fun resolve(ctx: Context): CreateGoogleWorkspaceMembershipPayload {
        var googleWorkspaceMembership: viaduct.api.grts.GoogleWorkspaceMembership? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            platform.requireEditorPermission(ctx, authService)
            val input = ctx.arguments.input
            googleWorkspaceMembership = platform.createMembership(
                ctx.authenticatedClient, ctx,
                input.externalGroupId.internalID, input.groupId.internalID, "MEMBER",
            )
            return CreateGoogleWorkspaceMembershipPayload.Builder(ctx).userErrors(errors).googleWorkspaceMembership(googleWorkspaceMembership).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
            return CreateGoogleWorkspaceMembershipPayload.Builder(ctx).userErrors(errors).build()
        }
    }
}
