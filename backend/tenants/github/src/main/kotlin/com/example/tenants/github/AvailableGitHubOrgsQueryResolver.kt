package com.example.tenants.github

import com.example.resolvers.*

import com.example.tenants.github.resolverbases.QueryResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.sync.GitHubOrgClient
import viaduct.api.resolver.Resolver
import viaduct.api.grts.AvailableGitHubOrg
import viaduct.api.grts.OrgTeam

@Resolver
class AvailableGitHubOrgsQueryResolver(
    private val githubOrgClient: GitHubOrgClient?,
    private val authService: ViaAccessAuthorizationService,
) : QueryResolvers.AvailableGitHubOrgs() {
    override suspend fun resolve(ctx: Context): List<AvailableGitHubOrg> {
        ctx.requireTenantPermission(authService, "github", TenantPermission.EDITOR)
        val client = githubOrgClient ?: return emptyList()
        return client.orgs.map { org ->
            val teams = client.listOrgTeams(org).map { team ->
                OrgTeam.Builder(ctx)
                    .id(team.id.toString())
                    .slug(team.slug)
                    .name(team.name)
                    .description(team.description)
                    .membersCount(team.membersCount)
                    .build()
            }
            AvailableGitHubOrg.Builder(ctx)
                .org(org)
                .teams(teams)
                .build()
        }
    }
}
