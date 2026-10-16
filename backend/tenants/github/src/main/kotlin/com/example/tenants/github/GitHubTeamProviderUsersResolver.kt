package com.example.tenants.github

import com.example.resolvers.*

import com.example.tenants.github.resolverbases.GitHubTeamResolvers
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.ProviderUserView

@Resolver(objectValueFragment = "fragment _ on GitHubTeam { id }")
class GitHubTeamProviderUsersResolver(
    private val viaAccessService: ViaAccessService,
) : GitHubTeamResolvers.ProviderUsers() {
    override suspend fun resolve(ctx: Context): List<ProviderUserView> {
        val externalGroupId = ctx.getObjectValue().getIdOrThrow().internalID
        val memberships = viaAccessService.getGitHubTeamMembershipsByGroup(ctx.authenticatedClient, externalGroupId)
        val groupIds = memberships.map { it.group_id }.distinct()
        return buildProviderUserViews(ctx, ctx.authenticatedClient, viaAccessService, groupIds, "github")
    }
}
