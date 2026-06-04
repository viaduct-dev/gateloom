package com.example.resolvers

import com.example.resolvers.resolverbases.AsanaProjectResolvers
import com.example.services.AsanaProjectMembershipEntity
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.AsanaPermission
import viaduct.api.grts.AsanaProjectMembership
import viaduct.api.grts.PolicySyncStatus

@Resolver(objectValueFragment = "fragment _ on AsanaProject { id }")
class AsanaProjectPoliciesResolver(
    private val viaAccessService: ViaAccessService
) : AsanaProjectResolvers.Memberships() {
    override suspend fun resolve(ctx: Context): List<AsanaProjectMembership> {
        val externalGroupId = ctx.getObjectValue().getId().internalID
        return viaAccessService.getAsanaProjectMembershipsByGroup(ctx.authenticatedClient, externalGroupId)
            .map { it.toGrt(ctx) }
    }
}

internal fun AsanaProjectMembershipEntity.toGrt(ctx: viaduct.api.context.ExecutionContext): AsanaProjectMembership =
    AsanaProjectMembership.Builder(ctx)
        .id(ctx.globalIDFor(AsanaProjectMembership.Reflection, id))
        .groupId(group_id)
        .externalGroupId(external_group_id)
        .permission(AsanaPermission.valueOf(permission))
        .syncStatus(PolicySyncStatus.valueOf(sync_status))
        .build()
