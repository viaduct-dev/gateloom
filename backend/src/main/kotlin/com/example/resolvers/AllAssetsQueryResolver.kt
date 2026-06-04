package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.AdminAssetView

@Resolver
class AllAssetsQueryResolver(
    private val viaAccessService: ViaAccessService
) : QueryResolvers.AllAssets() {
    override suspend fun resolve(ctx: Context): List<AdminAssetView> {
        val client = ctx.authenticatedClient
        val results = mutableListOf<AdminAssetView>()

        viaAccessService.getGitHubTeamGroups(client).forEach { (group, _) ->
            results += AdminAssetView.Builder(ctx)
                .id(group.id)
                .assetType(group.group_type)
                .externalId(group.external_id)
                .tenantName(group.tenant_name)
                .name(group.name)
                .build()
        }
        viaAccessService.getAsanaProjectGroups(client).forEach { (group, _) ->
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
