package com.example.tenants.google

import com.example.resolvers.*

import com.example.tenants.google.resolverbases.GoogleWorkspaceResolvers
import com.example.services.GoogleOrgMembershipEntity
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GoogleWorkspaceMembership
import viaduct.api.grts.PolicySyncStatus

@Resolver(objectValueFragment = "fragment _ on GoogleWorkspace { id }")
class GoogleWorkspaceMembershipsResolver(
    private val platform: GooglePlatform,
) : GoogleWorkspaceResolvers.Memberships() {
    override suspend fun resolve(ctx: Context): List<GoogleWorkspaceMembership> {
        val externalGroupId = ctx.getObjectValue().getIdOrThrow().internalID
        return platform.listMemberships(ctx.authenticatedClient, ctx, externalGroupId)
    }
}

internal fun GoogleOrgMembershipEntity.toGrt(ctx: viaduct.api.context.ExecutionContext): GoogleWorkspaceMembership =
    GoogleWorkspaceMembership.Builder(ctx)
        .id(ctx.globalIDFor(GoogleWorkspaceMembership.Reflection, id))
        .groupId(group_id)
        .externalGroupId(external_group_id)
        .syncStatus(PolicySyncStatus.valueOf(sync_status))
        .build()
