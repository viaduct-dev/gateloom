package com.example.resolvers

import com.example.resolvers.resolverbases.GoogleWorkspaceResolvers
import com.example.services.GoogleOrgMembershipEntity
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GoogleWorkspaceMembership
import viaduct.api.grts.PolicySyncStatus

@Resolver(objectValueFragment = "fragment _ on GoogleWorkspace { id }")
class GoogleWorkspaceMembershipsResolver(
    private val viaAccessService: ViaAccessService
) : GoogleWorkspaceResolvers.Memberships() {
    override suspend fun resolve(ctx: Context): List<GoogleWorkspaceMembership> {
        val externalGroupId = ctx.getObjectValue().getId().internalID
        return viaAccessService.getGoogleOrgMembershipsByGroup(ctx.authenticatedClient, externalGroupId)
            .map { it.toGrt(ctx) }
    }
}

internal fun GoogleOrgMembershipEntity.toGrt(ctx: viaduct.api.context.ExecutionContext): GoogleWorkspaceMembership =
    GoogleWorkspaceMembership.Builder(ctx)
        .id(ctx.globalIDFor(GoogleWorkspaceMembership.Reflection, id))
        .groupId(group_id)
        .externalGroupId(external_group_id)
        .syncStatus(PolicySyncStatus.valueOf(sync_status))
        .build()
