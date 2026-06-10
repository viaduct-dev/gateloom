package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.SyncJob

@Resolver
class PreviewAsanaAssetSyncResolver(
    private val viaAccessService: ViaAccessService,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.PreviewAsanaAssetSync() {
    override suspend fun resolve(ctx: Context): SyncJob {
        ctx.requireTenantPermission(authService, "asana", TenantPermission.EDITOR)
        val externalGroupId = decodeGlobalId(ctx.arguments.externalGroupId)
        val group = viaAccessService.getAsanaProjectGroupById(ctx.authenticatedClient, externalGroupId)?.first
            ?: error("External group not found: $externalGroupId")
        val entity = viaAccessService.createSyncJob(
            ctx.authenticatedClient, externalGroupId, group.group_type, group.tenant_name, "PREVIEW_ASSET"
        )
        return entity.toGrt(ctx)
    }
}
