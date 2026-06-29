package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GitHubOrgMembership

@Resolver
class CreateGitHubOrgMembershipResolver(
    private val platform: GitHubOrgPlatform,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.CreateGitHubOrgMembership() {
    override suspend fun resolve(ctx: Context): GitHubOrgMembership {
        platform.requireEditorPermission(ctx, authService)
        val input = ctx.arguments.input
        return platform.createMembership(
            ctx.authenticatedClient, ctx,
            input.externalGroupId.internalID, input.groupId.internalID, input.permission.name,
        )
    }
}
