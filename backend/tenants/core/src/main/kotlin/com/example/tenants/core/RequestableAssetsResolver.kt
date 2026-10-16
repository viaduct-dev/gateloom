package com.example.tenants.core

import com.example.resolvers.*

import com.example.tenants.core.resolverbases.QueryResolvers
import viaduct.api.resolver.Resolver
import viaduct.api.grts.RequestableAsset

@Resolver
class RequestableAssetsResolver : QueryResolvers.RequestableAssets() {
    override suspend fun resolve(ctx: Context): List<RequestableAsset> {
        val tenantName = ctx.arguments.tenantName
        val query = ctx.arguments.query

        val groups = ctx.authenticatedClient.getRequestableExternalGroups(tenantName, query)

        return groups.mapNotNull { group ->
            val available = availablePermissionsFor(group.group_type)
            if (available.isEmpty()) return@mapNotNull null
            RequestableAsset.Builder(ctx)
                .id(group.id)
                .tenantName(group.tenant_name)
                .groupType(group.group_type)
                .name(group.name)
                .externalId(group.external_id)
                .availablePermissions(available)
                .build()
        }
    }
}
