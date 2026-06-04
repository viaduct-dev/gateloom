package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.services.ExternalGroupEntity
import com.example.services.GitHubOrgGroupEntity
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GitHubOrg

@Resolver
class GitHubOrgGroupsQueryResolver(
    private val viaAccessService: ViaAccessService,
) : QueryResolvers.GithubOrgs() {
    override suspend fun resolve(ctx: Context): List<GitHubOrg> {
        return viaAccessService.getGitHubOrgGroups(ctx.authenticatedClient)
            .map { (group, org) -> org.toGrt(ctx, group) }
    }
}

internal fun GitHubOrgGroupEntity.toGrt(ctx: viaduct.api.context.ExecutionContext, group: ExternalGroupEntity): GitHubOrg =
    GitHubOrg.Builder(ctx)
        .id(ctx.globalIDFor(GitHubOrg.Reflection, group.id))
        .name(group.name)
        .org(org)
        .createdAt(group.created_at)
        .build()
