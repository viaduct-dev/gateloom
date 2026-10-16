package com.example.tenants.discord

import com.example.resolvers.*

import com.example.tenants.discord.resolverbases.QueryResolvers
import com.example.services.DiscordOrgGroupEntity
import com.example.services.ExternalGroupEntity
import com.example.services.ViaAccessService
import com.example.sync.DiscordClient
import viaduct.api.resolver.Resolver
import viaduct.api.grts.DiscordServer

@Resolver
class DiscordServersQueryResolver(
    private val platform: DiscordPlatform,
) : QueryResolvers.DiscordServers() {
    override suspend fun resolve(ctx: Context) =
        platform.listAssets(ctx.authenticatedClient, ctx)
}

@Resolver
class DiscordGuildsQueryResolver(
    private val viaAccessService: ViaAccessService,
    private val discordClient: DiscordClient?,
) : QueryResolvers.DiscordGuilds() {
    override suspend fun resolve(ctx: Context): List<DiscordServer> {
        val client = discordClient ?: return emptyList()
        val botGuilds = client.listGuilds()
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
