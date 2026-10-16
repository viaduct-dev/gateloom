package com.example.tenants.core

import com.example.resolvers.*

import com.example.tenants.core.resolverbases.QueryResolvers
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.AdminPolicyView

@Resolver
class GroupPoliciesQueryResolver(
    private val viaAccessService: ViaAccessService
) : QueryResolvers.GroupPolicies() {
    override suspend fun resolve(ctx: Context): List<AdminPolicyView> {
        require(ctx.isAdmin) { "Admin required" }
        val groupId = ctx.arguments.groupId
        val rows = viaAccessService.getPolicySummaryForGroup(ctx.authenticatedClient, groupId)
        return rows.map { row ->
            AdminPolicyView.Builder(ctx)
                .id("${groupId}:${row.external_id}")
                .groupId(groupId)
                .groupName("")
                .assetType(row.group_type)
                .assetExternalId(row.external_id)
                .assetName(row.group_name)
                .tenantName(row.group_type.lowercase().substringBefore("_"))
                .permission(row.permission)
                .syncStatus(row.sync_status)
                .build()
        }
    }
}
