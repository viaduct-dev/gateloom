package com.example.tenants.github

import com.example.resolvers.*

import com.example.buildUserError
import com.example.tenants.github.resolverbases.MutationResolvers
import com.example.services.GroupService
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import com.example.db.groupRef
import com.example.sync.GitHubOrgClient
import viaduct.api.resolver.Resolver
import viaduct.api.grts.DirectImportTeamPayload

@Resolver
class DirectImportTeamResolver(
    private val viaAccessService: ViaAccessService,
    private val groupService: GroupService,
    private val authService: ViaAccessAuthorizationService,
    private val githubOrgClient: GitHubOrgClient?,
) : MutationResolvers.DirectImportTeam() {
    override suspend fun resolve(ctx: Context): DirectImportTeamPayload {
        var group: viaduct.api.grts.Group? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            ctx.requireTenantPermission(authService, "github", TenantPermission.EDITOR)

            val input = ctx.arguments.input
            val org = input.org.ifBlank { githubOrgClient?.org ?: error("org is required") }

            // 1. Register the GitHub team as an external group
            val (externalGroup, _) = viaAccessService.createGitHubTeamGroup(
                ctx.authenticatedClient, org, input.teamSlug, input.groupName
            )

            // 2. Create the ViaAccess group
            val viaGroup = groupService.createGroup(
                ctx.authenticatedClient, input.groupName, null, ctx.userId
            )

            // 3. Link external group → ViaAccess group
            viaAccessService.upsertGitHubTeamMembership(
                ctx.authenticatedClient, externalGroup.id, viaGroup.id, "MEMBER"
            )

            group = ctx.groupRef(viaGroup.id)
            return DirectImportTeamPayload.Builder(ctx).userErrors(errors).group(group).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return DirectImportTeamPayload.Builder(ctx).userErrors(errors).group(group).build()
    }
}
