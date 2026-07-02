package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import com.example.sync.GitHubOrgClient
import viaduct.api.resolver.Resolver
import viaduct.api.grts.RegisterGitHubTeamPayload

@Resolver
class RegisterGitHubTeamResolver(
    private val viaAccessService: ViaAccessService,
    private val authService: ViaAccessAuthorizationService,
    private val githubOrgClient: GitHubOrgClient?,
) : MutationResolvers.RegisterGitHubTeam() {
    override suspend fun resolve(ctx: Context): RegisterGitHubTeamPayload {
        var gitHubTeam: viaduct.api.grts.GitHubTeam? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            ctx.requireTenantPermission(authService, "github", TenantPermission.EDITOR)

            val org = githubOrgClient?.org
                ?: error("GitHub org is not configured (GITHUB_ORG env var missing)")

            val input = ctx.arguments.input
            val (group, team) = viaAccessService.createGitHubTeamGroup(
                ctx.authenticatedClient, org, input.slug, input.name
            )
            gitHubTeam = team.toGrt(ctx, group)
            return RegisterGitHubTeamPayload.Builder(ctx).userErrors(errors).gitHubTeam(gitHubTeam).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
            return RegisterGitHubTeamPayload.Builder(ctx).userErrors(errors).build()
        }
    }
}
