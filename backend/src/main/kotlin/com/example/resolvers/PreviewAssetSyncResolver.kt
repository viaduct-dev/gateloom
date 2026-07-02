package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import com.example.sync.GitHubSyncExecutor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import viaduct.api.resolver.Resolver
import viaduct.api.grts.SyncJobPayload

@Resolver
class PreviewAssetSyncResolver(
    private val viaAccessService: ViaAccessService,
    private val githubSyncExecutor: GitHubSyncExecutor?,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.PreviewAssetSync() {
    override suspend fun resolve(ctx: Context): SyncJobPayload {
        var syncJob: viaduct.api.grts.SyncJob? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            ctx.requireTenantPermission(authService, "github", TenantPermission.EDITOR)
            val externalGroupId = decodeGlobalId(ctx.arguments.externalGroupId)

            val teamPair = viaAccessService.getGitHubTeamGroups(ctx.authenticatedClient).firstOrNull { it.first.id == externalGroupId }
            if (teamPair != null) {
                val (group, _) = teamPair
                val job = viaAccessService.createSyncJob(ctx.authenticatedClient, externalGroupId, group.group_type, group.tenant_name, "PREVIEW_ASSET")
                syncJob = job.toGrt(ctx)
            } else {
                error("External group not found: $externalGroupId")
            }
            return SyncJobPayload.Builder(ctx).userErrors(errors).syncJob(syncJob).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
            return SyncJobPayload.Builder(ctx).userErrors(errors).build()
        }
    }
}
