package com.example.tenants.core

import com.example.resolvers.*

import viaduct.api.grts.DashboardSummary
import viaduct.api.resolver.Resolver

@Resolver
class DashboardSummaryResolver : com.example.tenants.core.resolverbases.QueryResolvers.DashboardSummary() {
    override suspend fun resolve(ctx: Context): DashboardSummary {
        val groups = ctx.authenticatedClient.getGroups()
        val groupIds = groups.map { it.id }
        val members = ctx.authenticatedClient.getGroupMembersForGroups(groupIds)
        val policies = ctx.authenticatedClient.getPolicySummaryForGroups(groupIds)
        val statuses = policies.values.flatten().map { it.sync_status }
        val failedSyncCount = statuses.count { it == "FAILED" || it == "EXHAUSTED" }
        val syncHealth = when {
            failedSyncCount > 0 -> "failed"
            statuses.any { it == "DEGRADED" } -> "degraded"
            statuses.any { it == "PENDING" || it == "RUNNING" } -> "syncing"
            statuses.isEmpty() -> "unknown"
            else -> "healthy"
        }
        val externalGroups = ctx.authenticatedClient.getExternalGroups()
        val connectedProviders = externalGroups
            .map { it.tenant_name }
            .distinct()
            .sorted()

        return DashboardSummary.Builder(ctx)
            .groupCount(groups.size)
            .memberCount(members.size)
            .connectedProviderCount(connectedProviders.size)
            .connectedProviders(connectedProviders)
            .externalGroupCount(externalGroups.size)
            .mappedRelationshipCount(statuses.size)
            .syncHealth(syncHealth)
            .failedSyncCount(failedSyncCount)
            .build()
    }
}
