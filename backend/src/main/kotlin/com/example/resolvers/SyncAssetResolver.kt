package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import com.example.sync.GitHubSyncExecutor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import viaduct.api.resolver.Resolver
import viaduct.api.grts.SyncJob

@Resolver
class SyncAssetResolver(
    private val viaAccessService: ViaAccessService,
    private val githubSyncExecutor: GitHubSyncExecutor?,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.SyncAsset() {
    override suspend fun resolve(ctx: Context): SyncJob {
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
            return job.toGrt(ctx)
        }

        error("External group not found: $externalGroupId")
    }
}
