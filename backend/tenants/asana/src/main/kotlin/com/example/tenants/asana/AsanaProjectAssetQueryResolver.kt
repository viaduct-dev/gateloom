package com.example.tenants.asana

import com.example.resolvers.*

import com.example.tenants.asana.resolverbases.QueryResolvers
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.AsanaProject

@Resolver
class AsanaProjectAssetQueryResolver(
    private val viaAccessService: ViaAccessService
) : QueryResolvers.AsanaProject() {
    override suspend fun resolve(ctx: Context): AsanaProject? {
        val id = ctx.arguments.id.internalID
        val (group, project) = viaAccessService.getAsanaProjectGroupById(ctx.authenticatedClient, id) ?: return null
        return project.toGrt(ctx, group)
    }
}
