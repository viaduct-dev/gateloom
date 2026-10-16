package com.example.tenants.github

import com.example.resolvers.*

import com.example.tenants.github.resolverbases.QueryResolvers
import com.example.services.ExternalGroupEntity
import com.example.services.GitHubOrgGroupEntity
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GitHubOrg

@Resolver
class GitHubOrgGroupsQueryResolver(
    private val platform: GitHubOrgPlatform,
) : QueryResolvers.GithubOrgs() {
    override suspend fun resolve(ctx: Context) =
        platform.listAssets(ctx.authenticatedClient, ctx)
}

internal fun GitHubOrgGroupEntity.toGrt(ctx: viaduct.api.context.ExecutionContext, group: ExternalGroupEntity): GitHubOrg =
    GitHubOrg.Builder(ctx)
        .id(ctx.globalIDFor(GitHubOrg.Reflection, group.id))
        .name(group.name)
        .org(org)
        .createdAt(group.created_at)
        .build()
