package com.example.tenants.discord

import com.example.resolvers.*
import com.example.AuthenticatedSupabaseClient
import com.example.services.ViaAccessService
import viaduct.api.context.ExecutionContext
import viaduct.api.grts.*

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
