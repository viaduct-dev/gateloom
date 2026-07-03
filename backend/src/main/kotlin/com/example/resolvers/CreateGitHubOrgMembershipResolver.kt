package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.CreateGitHubOrgMembershipPayload

@Resolver
class CreateGitHubOrgMembershipResolver(
    private val platform: GitHubOrgPlatform,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.CreateGitHubOrgMembership() {
    override suspend fun resolve(ctx: Context): CreateGitHubOrgMembershipPayload {
        var gitHubOrgMembership: viaduct.api.grts.GitHubOrgMembership? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            platform.requireEditorPermission(ctx, authService)
            val input = ctx.arguments.input
            gitHubOrgMembership = platform.createMembership(
                ctx.authenticatedClient, ctx,
                input.externalGroupId.internalID, input.groupId.internalID, input.permission.name,
            )
            return CreateGitHubOrgMembershipPayload.Builder(ctx).userErrors(errors).gitHubOrgMembership(gitHubOrgMembership).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
            return CreateGitHubOrgMembershipPayload.Builder(ctx).userErrors(errors).build()
        }
    }
}
