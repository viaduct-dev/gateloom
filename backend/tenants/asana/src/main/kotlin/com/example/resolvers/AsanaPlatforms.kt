package com.example.resolvers

import com.example.AuthenticatedSupabaseClient
import com.example.services.ViaAccessService
import viaduct.api.context.ExecutionContext
import viaduct.api.grts.*

// Split out of ExternalPlatformImpls.kt when tenants:asana was stood up.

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

internal suspend fun enqueueReconcile(client: AuthenticatedSupabaseClient, externalGroupId: String) {
    val eg = client.getExternalGroupById(externalGroupId) ?: return
    client.createSyncJob(eg.id, eg.group_type, eg.tenant_name, "RECONCILE_ASSET")
}
