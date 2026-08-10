@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.services.ViaAccessService
import com.example.subtree.SubtreeClient
import com.example.subtree.fetchSyncJob
import viaduct.api.resolver.Resolver
import viaduct.api.grts.SyncJob

@Resolver
class SyncJobQueryResolver(
    private val viaAccessService: ViaAccessService,
    private val subtreeClient: SubtreeClient,
) : QueryResolvers.SyncJob() {
    override suspend fun resolve(ctx: Context): SyncJob? {
        val jobId = ctx.arguments.id.internalID
        viaAccessService.getSyncJob(ctx.authenticatedClient, jobId) ?: return null
        return subtreeClient.fetchSyncJob(ctx, jobId, ctx.ownedSelections())
    }
}
