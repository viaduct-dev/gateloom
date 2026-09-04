package com.example.resolvers

import com.example.AuthenticatedSupabaseClient
import com.example.services.ViaAccessService
import viaduct.api.context.ExecutionContext
import viaduct.api.grts.*

// Split out of ExternalPlatformImpls.kt when tenants:github was stood up.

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

class GitHubOrgPlatform(private val svc: ViaAccessService) :
    ExternalPlatform<GitHubOrg, GitHubOrgMembership> {

    override val tenantName = "github"

    override suspend fun listAssets(client: AuthenticatedSupabaseClient, ctx: ExecutionContext) =
        svc.getGitHubOrgGroups(client).map { (group, org) -> org.toGrt(ctx, group) }

    override suspend fun listMemberships(
        client: AuthenticatedSupabaseClient,
        ctx: ExecutionContext,
        externalGroupId: String,
    ) = svc.getGitHubOrgMembershipsByGroup(client, externalGroupId).map { it.toGrt(ctx) }

    override suspend fun createMembership(
        client: AuthenticatedSupabaseClient,
        ctx: ExecutionContext,
        externalGroupId: String,
        groupId: String,
        permission: String,
    ) = svc.createGitHubOrgMembership(client, externalGroupId, groupId, permission).toGrt(ctx)

    override suspend fun deleteMembership(
        client: AuthenticatedSupabaseClient,
        ctx: ExecutionContext,
        membershipId: String,
    ): Boolean {
        val externalGroupId = client.getGitHubOrgMembershipById(membershipId)?.external_group_id
        val result = svc.deleteGitHubOrgMembership(client, membershipId)
        if (externalGroupId != null) enqueueReconcile(client, externalGroupId)
        return result
    }
}

internal suspend fun enqueueReconcile(client: AuthenticatedSupabaseClient, externalGroupId: String) {
    val eg = client.getExternalGroupById(externalGroupId) ?: return
    client.createSyncJob(eg.id, eg.group_type, eg.tenant_name, "RECONCILE_ASSET")
}
