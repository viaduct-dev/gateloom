package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.SyncJob

@Resolver
class SyncDiscordServerResolver(
    private val viaAccessService: ViaAccessService,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.SyncDiscordServer() {
    override suspend fun resolve(ctx: Context): SyncJob {
        ctx.requireTenantPermission(authService, "discord", TenantPermission.EDITOR)
        val externalGroupId = ctx.arguments.externalGroupId.internalID
        val groups = viaAccessService.getDiscordOrgGroups(ctx.authenticatedClient)
        val group = groups.firstOrNull { it.first.id == externalGroupId }?.first
            ?: error("Discord server not found: $externalGroupId")
        val entity = viaAccessService.createSyncJob(
            ctx.authenticatedClient, externalGroupId, group.group_type, group.tenant_name, "RECONCILE_ASSET"
        )
        return entity.toGrt(ctx)
    }
}
