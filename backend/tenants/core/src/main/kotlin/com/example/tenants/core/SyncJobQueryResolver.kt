@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.tenants.core

import com.example.resolvers.*

import com.example.tenants.core.resolverbases.QueryResolvers
import com.example.services.ViaAccessService
import com.example.db.syncJobRef
import viaduct.api.resolver.Resolver
import viaduct.api.grts.SyncJob

@Resolver
class SyncJobQueryResolver(
    private val viaAccessService: ViaAccessService,
) : QueryResolvers.SyncJob() {
    override suspend fun resolve(ctx: Context): SyncJob? {
        val jobId = ctx.arguments.id.internalID
        viaAccessService.getSyncJob(ctx.authenticatedClient, jobId) ?: return null
        return ctx.syncJobRef(jobId)
    }
}
