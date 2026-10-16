package com.example.tenants.google

import com.example.resolvers.*
import com.example.AuthenticatedSupabaseClient
import com.example.services.ViaAccessService
import viaduct.api.context.ExecutionContext
import viaduct.api.grts.*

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
