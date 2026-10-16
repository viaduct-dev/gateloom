package com.example.tenants.discord

import com.example.tenants.discord.resolverbases.NodeResolvers
import dev.viaduct.persistence.runtime.db.DbClient
import viaduct.api.grts.DiscordServerRoleGroup
import viaduct.api.resolver.Resolver

@Resolver
class DiscordServerRoleGroupNodeResolver(
    private val dbClient: DbClient,
) : NodeResolvers.DiscordServerRoleGroup() {
    override suspend fun resolve(ctx: Context): DiscordServerRoleGroup =
        dbClient.fetchByInternalId(
            ctx,
            "discordServerRoleGroupCollection",
            ctx.id.internalID,
        )
}
