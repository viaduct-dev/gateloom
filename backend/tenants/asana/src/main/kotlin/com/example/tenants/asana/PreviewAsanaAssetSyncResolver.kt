package com.example.tenants.asana

import com.example.resolvers.*

import com.example.buildUserError
import com.example.tenants.asana.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import com.example.db.syncJobRef
import viaduct.api.resolver.Resolver
import viaduct.api.grts.SyncJobPayload

@Resolver
class PreviewAsanaAssetSyncResolver(
    private val viaAccessService: ViaAccessService,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.PreviewAsanaAssetSync() {
    override suspend fun resolve(ctx: Context): SyncJobPayload {
        var syncJob: viaduct.api.grts.SyncJob? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            ctx.requireTenantPermission(authService, "asana", TenantPermission.EDITOR)
            val externalGroupId = decodeGlobalId(ctx.arguments.externalGroupId)
            val group = viaAccessService.getAsanaProjectGroupById(ctx.authenticatedClient, externalGroupId)?.first
                ?: error("External group not found: $externalGroupId")
            val entity = viaAccessService.createSyncJob(
                ctx.authenticatedClient, externalGroupId, group.group_type, group.tenant_name, "PREVIEW_ASSET"
            )
            syncJob = ctx.syncJobRef(entity.id)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return SyncJobPayload.Builder(ctx).userErrors(errors).syncJob(syncJob).build()
    }
}
