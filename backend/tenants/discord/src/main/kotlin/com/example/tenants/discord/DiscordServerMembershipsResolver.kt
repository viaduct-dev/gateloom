package com.example.tenants.discord

import com.example.resolvers.*

import com.example.tenants.discord.resolverbases.DiscordServerResolvers
import com.example.services.DiscordOrgMembershipEntity
import viaduct.api.resolver.Resolver
import viaduct.api.grts.DiscordServerMembership
import viaduct.api.grts.PolicySyncStatus

@Resolver(objectValueFragment = "fragment _ on DiscordServer { id }")
class DiscordServerMembershipsResolver(
    private val platform: DiscordPlatform,
) : DiscordServerResolvers.Memberships() {
    override suspend fun resolve(ctx: Context): List<DiscordServerMembership> {
        val externalGroupId = ctx.getObjectValue().getIdOrThrow().internalID
        return platform.listMemberships(ctx.authenticatedClient, ctx, externalGroupId)
    }
}

internal fun DiscordOrgMembershipEntity.toGrt(ctx: viaduct.api.context.ExecutionContext): DiscordServerMembership =
    DiscordServerMembership.Builder(ctx)
        .id(ctx.globalIDFor(DiscordServerMembership.Reflection, id))
        .groupId(group_id)
        .externalGroupId(external_group_id)
        .syncStatus(PolicySyncStatus.valueOf(sync_status))
        .build()
