package com.example.tenants.core

import com.example.resolvers.*

import com.example.tenants.core.resolverbases.QueryResolvers
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.AdminAssetView

@Resolver
class AllAssetsQueryResolver(
    private val viaAccessService: ViaAccessService
) : QueryResolvers.AllAssets() {
    override suspend fun resolve(ctx: Context): List<AdminAssetView> {
        require(ctx.isAdmin) { "Admin required" }
        val client = ctx.authenticatedClient
        val results = mutableListOf<AdminAssetView>()

        val allGroups = buildList {
            addAll(viaAccessService.getGitHubTeamGroups(client).map { (g, _) -> g })
            addAll(viaAccessService.getGitHubOrgGroups(client).map { (g, _) -> g })
            addAll(viaAccessService.getAsanaProjectGroups(client).map { (g, _) -> g })
            addAll(viaAccessService.getDiscordOrgGroups(client).map { (g, _) -> g })
            addAll(viaAccessService.getGoogleOrgGroups(client).map { (g, _) -> g })
        }
        allGroups.forEach { group ->
            results += AdminAssetView.Builder(ctx)
                .id(group.id)
                .assetType(group.group_type)
                .externalId(group.external_id)
                .tenantName(group.tenant_name)
                .name(group.name)
                .build()
        }
        return results
    }
}
