package com.example.tenants.github

import com.example.resolvers.*
import com.example.AuthenticatedSupabaseClient
import com.example.services.ViaAccessService
import viaduct.api.context.ExecutionContext
import viaduct.api.grts.*

class GitHubTeamPlatform(private val svc: ViaAccessService) :
    ExternalPlatform<GitHubTeam, GitHubTeamMembership> {

    override val tenantName = "github"

    override suspend fun listAssets(client: AuthenticatedSupabaseClient, ctx: ExecutionContext) =
        svc.getGitHubTeamGroups(client).map { (group, team) -> team.toGrt(ctx, group) }

    override suspend fun listMemberships(
        client: AuthenticatedSupabaseClient,
        ctx: ExecutionContext,
        externalGroupId: String,
    ) = svc.getGitHubTeamMembershipsByGroup(client, externalGroupId).map { it.toGrt(ctx) }

    override suspend fun createMembership(
        client: AuthenticatedSupabaseClient,
        ctx: ExecutionContext,
        externalGroupId: String,
        groupId: String,
        permission: String,
    ) = svc.createGitHubTeamMembership(client, externalGroupId, groupId, permission).toGrt(ctx)

    override suspend fun deleteMembership(
        client: AuthenticatedSupabaseClient,
        ctx: ExecutionContext,
        membershipId: String,
    ): Boolean {
        val externalGroupId = client.getGitHubTeamMembershipById(membershipId)?.external_group_id
        val result = svc.deleteGitHubTeamMembership(client, membershipId)
        if (externalGroupId != null) enqueueReconcile(client, externalGroupId)
        return result
    }
}

// ── GitHub Org ────────────────────────────────────────────────────────────────
