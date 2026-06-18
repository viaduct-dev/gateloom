package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.services.ViaAccessService
import com.example.sync.DiscordClient
import org.slf4j.LoggerFactory
import viaduct.api.resolver.Resolver
import viaduct.api.grts.DiscordRole

@Resolver
class DiscordRolesQueryResolver(
    private val viaAccessService: ViaAccessService,
    private val discordClient: DiscordClient?,
) : QueryResolvers.DiscordRoles() {
    private val logger = LoggerFactory.getLogger(DiscordRolesQueryResolver::class.java)

    override suspend fun resolve(ctx: Context): List<DiscordRole> {
        val tokenPresent = System.getenv("DISCORD_BOT_TOKEN") != null
        logger.info("DiscordRolesQueryResolver: discordClient=${discordClient != null}, DISCORD_BOT_TOKEN present=$tokenPresent")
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
