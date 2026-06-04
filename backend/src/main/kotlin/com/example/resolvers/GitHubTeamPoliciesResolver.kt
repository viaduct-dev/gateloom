package com.example.resolvers

import com.example.resolvers.resolverbases.GitHubTeamResolvers
import com.example.services.GitHubTeamMembershipEntity
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GitHubTeamMembership
import viaduct.api.grts.GitHubTeamPermission
import viaduct.api.grts.PolicySyncStatus

@Resolver(objectValueFragment = "fragment _ on GitHubTeam { id }")
class GitHubTeamPoliciesResolver(
    private val viaAccessService: ViaAccessService
) : GitHubTeamResolvers.Memberships() {
    override suspend fun resolve(ctx: Context): List<GitHubTeamMembership> {
        val externalGroupId = ctx.getObjectValue().getId().internalID
        return viaAccessService.getGitHubTeamMembershipsByGroup(ctx.authenticatedClient, externalGroupId)
            .map { it.toGrt(ctx) }
    }
}

internal fun GitHubTeamMembershipEntity.toGrt(ctx: viaduct.api.context.ExecutionContext): GitHubTeamMembership =
    GitHubTeamMembership.Builder(ctx)
        .id(ctx.globalIDFor(GitHubTeamMembership.Reflection, id))
        .groupId(group_id)
        .externalGroupId(external_group_id)
        .permission(GitHubTeamPermission.valueOf(permission))
        .syncStatus(PolicySyncStatus.valueOf(sync_status))
        .build()
