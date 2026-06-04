package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.services.DiscordOrgGroupEntity
import com.example.services.ExternalGroupEntity
import com.example.services.ViaAccessService
import com.example.sync.DiscordClient
import viaduct.api.resolver.Resolver
import viaduct.api.grts.DiscordServer

@Resolver
class DiscordServersQueryResolver(
    private val viaAccessService: ViaAccessService
) : QueryResolvers.DiscordServers() {
    override suspend fun resolve(ctx: Context): List<DiscordServer> {
        return viaAccessService.getDiscordOrgGroups(ctx.authenticatedClient)
            .map { (group, discord) -> discord.toGrt(ctx, group) }
    }
}

@Resolver
class DiscordGuildsQueryResolver(
    private val viaAccessService: ViaAccessService,
    private val discordClient: DiscordClient?,
) : QueryResolvers.DiscordGuilds() {
    override suspend fun resolve(ctx: Context): List<DiscordServer> {
        val client = discordClient ?: return emptyList()
        // Fetch all guilds the bot is a member of from Discord API
        val botGuilds = client.listGuilds()
        // Filter out already-registered ones
        val registeredGuildIds = viaAccessService.getDiscordOrgGroups(ctx.authenticatedClient)
            .map { (_, discord) -> discord.guild_id }.toSet()
        return botGuilds
            .filter { it.id !in registeredGuildIds }
            .map { guild ->
                DiscordServer.Builder(ctx)
                    .id(ctx.globalIDFor(DiscordServer.Reflection, guild.id))
                    .name(guild.name)
                    .guildId(guild.id)
                    .createdAt("")
                    .build()
            }
    }
}

internal fun DiscordOrgGroupEntity.toGrt(ctx: viaduct.api.context.ExecutionContext, group: ExternalGroupEntity): DiscordServer =
    DiscordServer.Builder(ctx)
        .id(ctx.globalIDFor(DiscordServer.Reflection, group.id))
        .name(group.name)
        .guildId(guild_id)
        .createdAt(group.created_at)
        .build()
