package com.example.tenants.github

import com.example.resolvers.*

import com.example.tenants.github.resolverbases.QueryResolvers
import com.example.services.ExternalGroupEntity
import com.example.services.GitHubTeamGroupEntity
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GitHubTeam

@Resolver
class GitHubTeamAssetsQueryResolver(
    private val platform: GitHubTeamPlatform,
) : QueryResolvers.GithubTeams() {
    override suspend fun resolve(ctx: Context) =
        platform.listAssets(ctx.authenticatedClient, ctx)
}

internal fun GitHubTeamGroupEntity.toGrt(ctx: viaduct.api.context.ExecutionContext, group: ExternalGroupEntity): GitHubTeam =
    GitHubTeam.Builder(ctx)
        .id(ctx.globalIDFor(GitHubTeam.Reflection, group.id))
        .name(group.name)
        .org(org)
        .slug(slug)
        .createdAt(group.created_at)
        .build()
