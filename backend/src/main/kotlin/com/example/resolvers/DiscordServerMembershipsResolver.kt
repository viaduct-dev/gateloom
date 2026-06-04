package com.example.resolvers

import com.example.resolvers.resolverbases.DiscordServerResolvers
import com.example.services.DiscordOrgMembershipEntity
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.DiscordServerMembership
import viaduct.api.grts.PolicySyncStatus

@Resolver(objectValueFragment = "fragment _ on DiscordServer { id }")
class DiscordServerMembershipsResolver(
    private val viaAccessService: ViaAccessService
) : DiscordServerResolvers.Memberships() {
    override suspend fun resolve(ctx: Context): List<DiscordServerMembership> {
        val externalGroupId = ctx.getObjectValue().getId().internalID
        return viaAccessService.getDiscordOrgMembershipsByGroup(ctx.authenticatedClient, externalGroupId)
            .map { it.toGrt(ctx) }
    }
}

internal fun DiscordOrgMembershipEntity.toGrt(ctx: viaduct.api.context.ExecutionContext): DiscordServerMembership =
    DiscordServerMembership.Builder(ctx)
        .id(ctx.globalIDFor(DiscordServerMembership.Reflection, id))
        .groupId(group_id)
        .externalGroupId(external_group_id)
        .syncStatus(PolicySyncStatus.valueOf(sync_status))
        .build()
