package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.VoidPayload

@Resolver
class DeleteGoogleWorkspaceMembershipResolver(
    private val platform: GooglePlatform,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.DeleteGoogleWorkspaceMembership() {
    override suspend fun resolve(ctx: Context): VoidPayload {
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            platform.requireEditorPermission(ctx, authService)
            platform.deleteMembership(
                ctx.authenticatedClient, ctx,
                ctx.arguments.input.membershipId.internalID,
            )
            return VoidPayload.Builder(ctx).userErrors(errors).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
            return VoidPayload.Builder(ctx).userErrors(errors).build()
        }
    }
}
