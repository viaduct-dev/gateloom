package com.example.tenants.discord

import com.example.resolvers.*

import com.example.tenants.discord.resolverbases.QueryResolvers
import com.example.services.DiscordServerRoleGroupEntity
import com.example.services.ExternalGroupEntity
import com.example.services.ViaAccessService
import com.example.sync.DiscordClient
import viaduct.api.resolver.Resolver
import viaduct.api.context.ExecutionContext
import viaduct.api.grts.DiscordServerRole

@Resolver
class DiscordServerRolesQueryResolver(
    private val platform: DiscordServerRolePlatform,
) : QueryResolvers.DiscordServerRoles() {
    override suspend fun resolve(ctx: Context) =
        platform.listAssets(ctx.authenticatedClient, ctx)
}

@Resolver
class DiscordRolesForServerQueryResolver(
    private val viaAccessService: ViaAccessService,
    private val discordClient: DiscordClient?,
) : QueryResolvers.DiscordRolesForServer() {
    override suspend fun resolve(ctx: Context): List<DiscordServerRole> {
        val client = discordClient ?: return emptyList()
        val serverId = ctx.arguments.serverId.internalID

        // Get the guild_id for this server
        val (_, discordGroup) = viaAccessService.getDiscordOrgGroups(ctx.authenticatedClient)
            .firstOrNull { (group, _) -> group.id == serverId } ?: return emptyList()

        val registeredRoleIds = viaAccessService.getDiscordServerRoleGroupsByServer(ctx.authenticatedClient, serverId)
            .map { (_, role) -> role.role_id }.toSet()

        return client.listRoles(discordGroup.guild_id)
            .filter { !it.managed && it.name != "@everyone" && it.id !in registeredRoleIds }
            .sortedByDescending { it.position }
            .map { role ->
                DiscordServerRole.Builder(ctx)
                    .id(ctx.globalIDFor(DiscordServerRole.Reflection, "${serverId}:${role.id}"))
                    .name(role.name)
                    .roleId(role.id)
                    .serverId(serverId)
                    .createdAt("")
                    .build()
            }
    }
}

internal fun DiscordServerRoleGroupEntity.toGrt(ctx: ExecutionContext, group: ExternalGroupEntity): DiscordServerRole =
    DiscordServerRole.Builder(ctx)
        .id(ctx.globalIDFor(DiscordServerRole.Reflection, group.id))
        .name(group.name)
        .roleId(role_id)
        .serverId(server_id)
        .createdAt(group.created_at)
        .build()
