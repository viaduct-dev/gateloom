package com.example.resolvers

import com.example.AuthenticatedSupabaseClient
import com.example.services.ViaAccessService
import org.slf4j.LoggerFactory
import viaduct.api.context.ExecutionContext
import viaduct.api.grts.*

private val log = LoggerFactory.getLogger("ExternalPlatform")

// GitHubTeamPlatform/GitHubOrgPlatform moved to tenants:github's own GitHubPlatforms.kt when
// tenants:github was stood up.

// ── Discord ───────────────────────────────────────────────────────────────────

class DiscordPlatform(private val svc: ViaAccessService) :
    ExternalPlatform<DiscordServer, DiscordServerMembership> {

    override val tenantName = "discord"

    override suspend fun listAssets(client: AuthenticatedSupabaseClient, ctx: ExecutionContext) =
        svc.getDiscordOrgGroups(client).map { (group, discord) -> discord.toGrt(ctx, group) }

    override suspend fun listMemberships(
        client: AuthenticatedSupabaseClient,
        ctx: ExecutionContext,
        externalGroupId: String,
    ) = svc.getDiscordOrgMembershipsByGroup(client, externalGroupId).map { it.toGrt(ctx) }

    override suspend fun createMembership(
        client: AuthenticatedSupabaseClient,
        ctx: ExecutionContext,
        externalGroupId: String,
        groupId: String,
        permission: String,
    ) = svc.createDiscordOrgMembership(client, externalGroupId, groupId, "MEMBER").toGrt(ctx)

    override suspend fun deleteMembership(
        client: AuthenticatedSupabaseClient,
        ctx: ExecutionContext,
        membershipId: String,
    ): Boolean {
        val externalGroupId = client.getDiscordOrgMembershipById(membershipId)?.external_group_id
        val result = svc.deleteDiscordOrgMembership(client, membershipId)
        if (externalGroupId != null) enqueueReconcile(client, externalGroupId)
        return result
    }
}

// ── Discord Server Roles ───────────────────────────────────────────────────

class DiscordServerRolePlatform(private val svc: ViaAccessService) :
    ExternalPlatform<DiscordServerRole, DiscordServerRoleMembership> {

    override val tenantName = "discord"

    override suspend fun listAssets(client: AuthenticatedSupabaseClient, ctx: ExecutionContext) =
        svc.getDiscordServerRoleGroups(client).map { (group, role) -> role.toGrt(ctx, group) }

    override suspend fun listMemberships(
        client: AuthenticatedSupabaseClient,
        ctx: ExecutionContext,
        externalGroupId: String,
    ) = svc.getDiscordServerRoleMembershipsByGroup(client, externalGroupId).map { it.toGrt(ctx) }

    override suspend fun createMembership(
        client: AuthenticatedSupabaseClient,
        ctx: ExecutionContext,
        externalGroupId: String,
        groupId: String,
        permission: String,
    ): DiscordServerRoleMembership {
        val membership = svc.createDiscordServerRoleMembership(client, externalGroupId, groupId)
        // Reconcile runs at the server level — role sync is handled by server-level jobs
        val serverId = client.getDiscordServerRoleGroupById(externalGroupId)?.server_id
        if (serverId != null) enqueueReconcile(client, serverId)
        return membership.toGrt(ctx)
    }

    override suspend fun deleteMembership(
        client: AuthenticatedSupabaseClient,
        ctx: ExecutionContext,
        membershipId: String,
    ): Boolean {
        val externalGroupId = client.getDiscordServerRoleMembershipById(membershipId)?.external_group_id
        val result = svc.deleteDiscordServerRoleMembership(client, membershipId)
        if (externalGroupId != null) {
            val serverId = client.getDiscordServerRoleGroupById(externalGroupId)?.server_id
            if (serverId != null) enqueueReconcile(client, serverId)
        }
        return result
    }
}

// ── Google ────────────────────────────────────────────────────────────────────

class GooglePlatform(private val svc: ViaAccessService) :
    ExternalPlatform<GoogleWorkspace, GoogleWorkspaceMembership> {

    override val tenantName = "google"

    override suspend fun listAssets(client: AuthenticatedSupabaseClient, ctx: ExecutionContext) =
        svc.getGoogleOrgGroups(client).map { (group, google) -> google.toGrt(ctx, group) }

    override suspend fun listMemberships(
        client: AuthenticatedSupabaseClient,
        ctx: ExecutionContext,
        externalGroupId: String,
    ) = svc.getGoogleOrgMembershipsByGroup(client, externalGroupId).map { it.toGrt(ctx) }

    override suspend fun createMembership(
        client: AuthenticatedSupabaseClient,
        ctx: ExecutionContext,
        externalGroupId: String,
        groupId: String,
        permission: String,
    ) = svc.createGoogleOrgMembership(client, externalGroupId, groupId, "MEMBER").toGrt(ctx)

    override suspend fun deleteMembership(
        client: AuthenticatedSupabaseClient,
        ctx: ExecutionContext,
        membershipId: String,
    ): Boolean {
        val externalGroupId = client.getGoogleOrgMembershipById(membershipId)?.external_group_id
        val result = svc.deleteGoogleOrgMembership(client, membershipId)
        if (externalGroupId != null) enqueueReconcile(client, externalGroupId)
        return result
    }
}

// ── Asana ─────────────────────────────────────────────────────────────────────

class AsanaPlatform(private val svc: ViaAccessService) :
    ExternalPlatform<AsanaProject, AsanaProjectMembership> {

    override val tenantName = "asana"

    override suspend fun listAssets(client: AuthenticatedSupabaseClient, ctx: ExecutionContext) =
        svc.getAsanaProjectGroups(client).map { (group, project) -> project.toGrt(ctx, group) }

    override suspend fun listMemberships(
        client: AuthenticatedSupabaseClient,
        ctx: ExecutionContext,
        externalGroupId: String,
    ) = svc.getAsanaProjectMembershipsByGroup(client, externalGroupId).map { it.toGrt(ctx) }

    override suspend fun createMembership(
        client: AuthenticatedSupabaseClient,
        ctx: ExecutionContext,
        externalGroupId: String,
        groupId: String,
        permission: String,
    ) = svc.createAsanaProjectMembership(client, externalGroupId, groupId, permission).toGrt(ctx)

    override suspend fun deleteMembership(
        client: AuthenticatedSupabaseClient,
        ctx: ExecutionContext,
        membershipId: String,
    ): Boolean {
        val externalGroupId = client.getAsanaProjectMembershipById(membershipId)?.external_group_id
        val result = svc.deleteAsanaProjectMembership(client, membershipId)
        if (externalGroupId != null) enqueueReconcile(client, externalGroupId)
        return result
    }
}

// ── Helper ────────────────────────────────────────────────────────────────────

internal suspend fun enqueueReconcile(client: AuthenticatedSupabaseClient, externalGroupId: String) {
    val eg = client.getExternalGroupById(externalGroupId) ?: return
    client.createSyncJob(eg.id, eg.group_type, eg.tenant_name, "RECONCILE_ASSET")
}
