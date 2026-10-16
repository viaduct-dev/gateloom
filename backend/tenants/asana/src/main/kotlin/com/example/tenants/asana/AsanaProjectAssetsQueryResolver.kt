package com.example.tenants.asana

import com.example.resolvers.*

import com.example.tenants.asana.resolverbases.QueryResolvers
import com.example.services.AsanaProjectGroupEntity
import com.example.services.ExternalGroupEntity
import viaduct.api.resolver.Resolver
import viaduct.api.grts.AsanaProject

@Resolver
class AsanaProjectAssetsQueryResolver(
    private val platform: AsanaPlatform,
) : QueryResolvers.AsanaProjects() {
    override suspend fun resolve(ctx: Context) =
        platform.listAssets(ctx.authenticatedClient, ctx)
}

internal fun AsanaProjectGroupEntity.toGrt(ctx: viaduct.api.context.ExecutionContext, group: ExternalGroupEntity): AsanaProject =
    AsanaProject.Builder(ctx)
        .id(ctx.globalIDFor(AsanaProject.Reflection, group.id))
        .name(group.name)
        .gid(gid)
        .createdAt(group.created_at)
        .build()
