package com.example.tenants.google

import com.example.resolvers.*

import com.example.tenants.google.resolverbases.QueryResolvers
import com.example.services.ExternalGroupEntity
import com.example.services.GoogleOrgGroupEntity
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GoogleWorkspace

@Resolver
class GoogleWorkspacesQueryResolver(
    private val platform: GooglePlatform,
) : QueryResolvers.GoogleWorkspaces() {
    override suspend fun resolve(ctx: Context) =
        platform.listAssets(ctx.authenticatedClient, ctx)
}

@Resolver
class GoogleDomainsQueryResolver(
    private val platform: GooglePlatform,
) : QueryResolvers.GoogleDomains() {
    override suspend fun resolve(ctx: Context) =
        platform.listAssets(ctx.authenticatedClient, ctx)
}

internal fun GoogleOrgGroupEntity.toGrt(ctx: viaduct.api.context.ExecutionContext, group: ExternalGroupEntity): GoogleWorkspace =
    GoogleWorkspace.Builder(ctx)
        .id(ctx.globalIDFor(GoogleWorkspace.Reflection, group.id))
        .name(group.name)
        .domain(domain)
        .createdAt(group.created_at)
        .build()
