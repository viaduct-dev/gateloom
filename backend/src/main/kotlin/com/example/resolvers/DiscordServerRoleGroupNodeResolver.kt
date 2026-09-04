package com.example.resolvers

import com.example.resolvers.resolverbases.NodeResolvers
import dev.viaduct.persistence.runtime.db.DbClient
import viaduct.api.grts.DiscordServerRoleGroup
import viaduct.api.resolver.Resolver

// Split out of PersistentNodeResolvers.kt when tenants:db was stood up: this is the one
// @db-tagged Discord type and moves with the discord tenant, which hasn't been split out yet.
@Resolver
class DiscordServerRoleGroupNodeResolver(
    private val dbClient: DbClient,
) : NodeResolvers.DiscordServerRoleGroup() {
    override suspend fun resolve(ctx: Context): DiscordServerRoleGroup =
        dbClient.fetchByInternalId(
            ctx,
            "discordServerRoleGroupCollection",
            ctx.id.internalID,
            ctx.ownedSelections(),
            ctx.selections(),
        )
}
