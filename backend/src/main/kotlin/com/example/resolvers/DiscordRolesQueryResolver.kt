package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.services.ViaAccessService
import com.example.sync.DiscordClient
import viaduct.api.resolver.Resolver
import viaduct.api.grts.DiscordRole

@Resolver
class DiscordRolesQueryResolver(
    private val viaAccessService: ViaAccessService,
    private val discordClient: DiscordClient?,
) : QueryResolvers.DiscordRoles() {
    override suspend fun resolve(ctx: Context): List<DiscordRole> {
        val client = discordClient ?: return emptyList()
        val serverId = ctx.arguments.serverId.internalID

        val (_, discordGroup) = viaAccessService.getDiscordOrgGroups(ctx.authenticatedClient)
            .firstOrNull { (group, _) -> group.id == serverId }
            ?: return emptyList()

        return client.listRoles(discordGroup.guild_id)
            .filter { !it.managed && it.name != "@everyone" }
            .sortedByDescending { it.position }
            .map { role ->
                DiscordRole.Builder(ctx)
                    .roleId(role.id)
                    .name(role.name)
                    .color(role.color)
                    .position(role.position)
                    .build()
            }
    }
}
