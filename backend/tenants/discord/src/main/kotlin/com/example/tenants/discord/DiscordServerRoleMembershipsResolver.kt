package com.example.tenants.discord

import com.example.resolvers.*

import com.example.tenants.discord.resolverbases.DiscordServerRoleResolvers
import com.example.services.DiscordServerRoleMembershipEntity
import viaduct.api.resolver.Resolver
import viaduct.api.context.ExecutionContext
import viaduct.api.grts.DiscordServerRoleMembership
import viaduct.api.grts.PolicySyncStatus

@Resolver(objectValueFragment = "fragment _ on DiscordServerRole { id }")
class DiscordServerRoleMembershipsResolver(
    private val platform: DiscordServerRolePlatform,
) : DiscordServerRoleResolvers.Memberships() {
    override suspend fun resolve(ctx: Context): List<DiscordServerRoleMembership> {
        val externalGroupId = ctx.getObjectValue().getIdOrThrow().internalID
        return platform.listMemberships(ctx.authenticatedClient, ctx, externalGroupId)
    }
}

internal fun DiscordServerRoleMembershipEntity.toGrt(ctx: ExecutionContext): DiscordServerRoleMembership =
    DiscordServerRoleMembership.Builder(ctx)
        .id(ctx.globalIDFor(DiscordServerRoleMembership.Reflection, id))
        .groupId(group_id)
        .externalGroupId(external_group_id)
        .syncStatus(PolicySyncStatus.valueOf(sync_status))
        .build()
