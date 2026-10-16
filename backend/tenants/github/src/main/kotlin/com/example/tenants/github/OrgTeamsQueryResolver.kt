package com.example.tenants.github

import com.example.resolvers.*

import com.example.tenants.github.resolverbases.QueryResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.sync.GitHubOrgClient
import viaduct.api.resolver.Resolver
import viaduct.api.grts.OrgTeam

@Resolver
class OrgTeamsQueryResolver(
    private val githubOrgClient: GitHubOrgClient?,
    private val authService: ViaAccessAuthorizationService,
) : QueryResolvers.OrgTeams() {
    override suspend fun resolve(ctx: Context): List<OrgTeam> {
        ctx.requireTenantPermission(authService, "github", TenantPermission.EDITOR)
        val client = githubOrgClient ?: return emptyList()
        return client.listOrgTeams().map { team ->
            OrgTeam.Builder(ctx)
                .id(team.id.toString())
                .slug(team.slug)
                .name(team.name)
                .description(team.description)
                .membersCount(team.membersCount)
                .build()
        }
    }
}
