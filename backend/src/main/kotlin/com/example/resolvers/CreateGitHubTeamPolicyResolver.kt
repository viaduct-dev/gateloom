package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GitHubTeamMembership

@Resolver
class CreateGitHubTeamPolicyResolver(
    private val platform: GitHubTeamPlatform,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.CreateGitHubTeamMembership() {
    override suspend fun resolve(ctx: Context): GitHubTeamMembership {
        platform.requireEditorPermission(ctx, authService)
        val input = ctx.arguments.input
        return platform.createMembership(
            ctx.authenticatedClient, ctx,
            input.externalGroupId.internalID, input.groupId.internalID, input.permission.name,
        )
    }
}
