package com.example.tenants.github

import com.example.resolvers.*

import com.example.buildUserError
import com.example.tenants.github.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import com.example.sync.GitHubSyncExecutor
import com.example.db.syncJobRef
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import viaduct.api.resolver.Resolver
import viaduct.api.grts.SyncJobPayload

@Resolver
class SyncAssetResolver(
    private val viaAccessService: ViaAccessService,
    private val githubSyncExecutor: GitHubSyncExecutor?,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.SyncAsset() {
    override suspend fun resolve(ctx: Context): SyncJobPayload {
        var syncJob: viaduct.api.grts.SyncJob? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            ctx.requireTenantPermission(authService, "github", TenantPermission.EDITOR)
            val externalGroupId = decodeGlobalId(ctx.arguments.externalGroupId)

            val teamPair = viaAccessService.getGitHubTeamGroups(ctx.authenticatedClient).firstOrNull { it.first.id == externalGroupId }
            if (teamPair != null) {
                val (group, team) = teamPair
                val job = viaAccessService.createSyncJob(ctx.authenticatedClient, externalGroupId, group.group_type, group.tenant_name, "RECONCILE_ASSET")
                if (githubSyncExecutor != null) {
                    CoroutineScope(Dispatchers.IO).launch {
                        githubSyncExecutor.executeTeamSync(ctx.authenticatedClient, job, team.slug)
                    }
                }
                syncJob = ctx.syncJobRef(job.id)
            } else {
                error("External group not found: $externalGroupId")
            }
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return SyncJobPayload.Builder(ctx).userErrors(errors).syncJob(syncJob).build()
    }
}
