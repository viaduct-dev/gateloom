package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.DeleteGitHubTeamMembershipPayload

@Resolver
class DeleteGitHubTeamPolicyResolver(
    private val platform: GitHubTeamPlatform,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.DeleteGitHubTeamMembership() {
    override suspend fun resolve(ctx: Context): DeleteGitHubTeamMembershipPayload {
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            platform.requireEditorPermission(ctx, authService)
            platform.deleteMembership(
                ctx.authenticatedClient, ctx,
                ctx.arguments.input.membershipId.internalID,
            )
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return DeleteGitHubTeamMembershipPayload.Builder(ctx).userErrors(errors).build()
    }
}
