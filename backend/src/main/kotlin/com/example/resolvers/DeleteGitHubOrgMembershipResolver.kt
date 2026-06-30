package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.DeleteGitHubOrgMembershipPayload

@Resolver
class DeleteGitHubOrgMembershipResolver(
    private val platform: GitHubOrgPlatform,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.DeleteGitHubOrgMembership() {
    override suspend fun resolve(ctx: Context): DeleteGitHubOrgMembershipPayload {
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
        return DeleteGitHubOrgMembershipPayload.Builder(ctx).userErrors(errors).build()
    }
}
