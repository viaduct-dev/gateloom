package com.example.tenants.discord

import com.example.resolvers.*
import com.example.AuthenticatedSupabaseClient
import com.example.services.ViaAccessService
import viaduct.api.context.ExecutionContext
import viaduct.api.grts.*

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
