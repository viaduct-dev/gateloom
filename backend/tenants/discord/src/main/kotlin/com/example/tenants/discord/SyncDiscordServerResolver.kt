package com.example.tenants.discord

import com.example.resolvers.*

import com.example.buildUserError
import com.example.tenants.discord.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import com.example.db.syncJobRef
import viaduct.api.resolver.Resolver
import viaduct.api.grts.SyncJobPayload

@Resolver
class SyncDiscordServerResolver(
    private val viaAccessService: ViaAccessService,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.SyncDiscordServer() {
    override suspend fun resolve(ctx: Context): SyncJobPayload {
        var syncJob: viaduct.api.grts.SyncJob? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            ctx.requireTenantPermission(authService, "discord", TenantPermission.EDITOR)
            val externalGroupId = ctx.arguments.externalGroupId.internalID
            val groups = viaAccessService.getDiscordOrgGroups(ctx.authenticatedClient)
            val group = groups.firstOrNull { it.first.id == externalGroupId }?.first
                ?: error("Discord server not found: $externalGroupId")
            val entity = viaAccessService.createSyncJob(
                ctx.authenticatedClient, externalGroupId, group.group_type, group.tenant_name, "RECONCILE_ASSET"
            )
            syncJob = ctx.syncJobRef(entity.id)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return SyncJobPayload.Builder(ctx).userErrors(errors).syncJob(syncJob).build()
    }
}
