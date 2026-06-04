package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.services.ExternalGroupEntity
import com.example.services.GitHubTeamGroupEntity
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GitHubTeam

@Resolver
class GitHubTeamAssetsQueryResolver(
    private val viaAccessService: ViaAccessService
) : QueryResolvers.GithubTeams() {
    override suspend fun resolve(ctx: Context): List<GitHubTeam> {
        return viaAccessService.getGitHubTeamGroups(ctx.authenticatedClient)
            .map { (group, team) -> team.toGrt(ctx, group) }
    }
}

internal fun GitHubTeamGroupEntity.toGrt(ctx: viaduct.api.context.ExecutionContext, group: ExternalGroupEntity): GitHubTeam =
    GitHubTeam.Builder(ctx)
        .id(ctx.globalIDFor(GitHubTeam.Reflection, group.id))
        .name(group.name)
        .org(org)
        .slug(slug)
        .createdAt(group.created_at)
        .build()
