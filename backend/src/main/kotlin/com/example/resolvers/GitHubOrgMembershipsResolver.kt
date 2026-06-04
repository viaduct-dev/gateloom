package com.example.resolvers

import com.example.resolvers.resolverbases.GitHubOrgResolvers
import com.example.services.GitHubOrgMembershipEntity
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GitHubOrgMembership
import viaduct.api.grts.GitHubTeamPermission
import viaduct.api.grts.PolicySyncStatus

@Resolver(objectValueFragment = "fragment _ on GitHubOrg { id }")
class GitHubOrgMembershipsResolver(
    private val viaAccessService: ViaAccessService
) : GitHubOrgResolvers.Memberships() {
    override suspend fun resolve(ctx: Context): List<GitHubOrgMembership> {
        val externalGroupId = ctx.getObjectValue().getId().internalID
        return viaAccessService.getGitHubOrgMembershipsByGroup(ctx.authenticatedClient, externalGroupId)
            .map { it.toGrt(ctx) }
    }
}

internal fun GitHubOrgMembershipEntity.toGrt(ctx: viaduct.api.context.ExecutionContext): GitHubOrgMembership =
    GitHubOrgMembership.Builder(ctx)
        .id(ctx.globalIDFor(GitHubOrgMembership.Reflection, id))
        .groupId(group_id)
        .externalGroupId(external_group_id)
        .permission(GitHubTeamPermission.valueOf(permission))
        .syncStatus(PolicySyncStatus.valueOf(sync_status))
        .build()
