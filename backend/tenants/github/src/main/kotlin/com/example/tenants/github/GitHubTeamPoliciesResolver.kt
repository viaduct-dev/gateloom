package com.example.tenants.github

import com.example.resolvers.*

import com.example.tenants.github.resolverbases.GitHubTeamResolvers
import com.example.services.GitHubTeamMembershipEntity
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GitHubTeamMembership
import viaduct.api.grts.GitHubTeamPermission
import viaduct.api.grts.PolicySyncStatus

@Resolver(objectValueFragment = "fragment _ on GitHubTeam { id }")
class GitHubTeamPoliciesResolver(
    private val platform: GitHubTeamPlatform,
) : GitHubTeamResolvers.Memberships() {
    override suspend fun resolve(ctx: Context): List<GitHubTeamMembership> {
        val externalGroupId = ctx.getObjectValue().getIdOrThrow().internalID
        return platform.listMemberships(ctx.authenticatedClient, ctx, externalGroupId)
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
