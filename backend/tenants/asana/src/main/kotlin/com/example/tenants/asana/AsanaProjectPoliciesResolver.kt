package com.example.tenants.asana

import com.example.resolvers.*

import com.example.tenants.asana.resolverbases.AsanaProjectResolvers
import com.example.services.AsanaProjectMembershipEntity
import viaduct.api.resolver.Resolver
import viaduct.api.grts.AsanaPermission
import viaduct.api.grts.AsanaProjectMembership
import viaduct.api.grts.PolicySyncStatus

@Resolver(objectValueFragment = "fragment _ on AsanaProject { id }")
class AsanaProjectPoliciesResolver(
    private val platform: AsanaPlatform,
) : AsanaProjectResolvers.Memberships() {
    override suspend fun resolve(ctx: Context): List<AsanaProjectMembership> {
        val externalGroupId = ctx.getObjectValue().getIdOrThrow().internalID
        return platform.listMemberships(ctx.authenticatedClient, ctx, externalGroupId)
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
