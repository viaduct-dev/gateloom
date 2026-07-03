package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.CreateGitHubTeamMembershipPayload

@Resolver
class CreateGitHubTeamPolicyResolver(
    private val platform: GitHubTeamPlatform,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.CreateGitHubTeamMembership() {
    override suspend fun resolve(ctx: Context): CreateGitHubTeamMembershipPayload {
        var gitHubTeamMembership: viaduct.api.grts.GitHubTeamMembership? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            platform.requireEditorPermission(ctx, authService)
            val input = ctx.arguments.input
            gitHubTeamMembership = platform.createMembership(
                ctx.authenticatedClient, ctx,
                input.externalGroupId.internalID, input.groupId.internalID, input.permission.name,
            )
            return CreateGitHubTeamMembershipPayload.Builder(ctx).userErrors(errors).gitHubTeamMembership(gitHubTeamMembership).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
            return CreateGitHubTeamMembershipPayload.Builder(ctx).userErrors(errors).build()
        }
    }
}
