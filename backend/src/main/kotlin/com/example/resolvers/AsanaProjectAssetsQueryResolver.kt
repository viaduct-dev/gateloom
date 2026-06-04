package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.services.AsanaProjectGroupEntity
import com.example.services.ExternalGroupEntity
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.AsanaProject

@Resolver
class AsanaProjectAssetsQueryResolver(
    private val viaAccessService: ViaAccessService
) : QueryResolvers.AsanaProjects() {
    override suspend fun resolve(ctx: Context): List<AsanaProject> {
        return viaAccessService.getAsanaProjectGroups(ctx.authenticatedClient)
            .map { (group, project) -> project.toGrt(ctx, group) }
    }
}

internal fun AsanaProjectGroupEntity.toGrt(ctx: viaduct.api.context.ExecutionContext, group: ExternalGroupEntity): AsanaProject =
    AsanaProject.Builder(ctx)
        .id(ctx.globalIDFor(AsanaProject.Reflection, group.id))
        .name(group.name)
        .gid(gid)
        .createdAt(group.created_at)
        .build()
