package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.services.GoogleOrgGroupEntity
import com.example.services.ExternalGroupEntity
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GoogleWorkspace

@Resolver
class GoogleWorkspacesQueryResolver(
    private val viaAccessService: ViaAccessService
) : QueryResolvers.GoogleWorkspaces() {
    override suspend fun resolve(ctx: Context): List<GoogleWorkspace> {
        return viaAccessService.getGoogleOrgGroups(ctx.authenticatedClient)
            .map { (group, google) -> google.toGrt(ctx, group) }
    }
}

@Resolver
class GoogleDomainsQueryResolver(
    private val viaAccessService: ViaAccessService,
) : QueryResolvers.GoogleDomains() {
    override suspend fun resolve(ctx: Context): List<GoogleWorkspace> {
        return viaAccessService.getGoogleOrgGroups(ctx.authenticatedClient)
            .map { (group, google) -> google.toGrt(ctx, group) }
    }
}

internal fun GoogleOrgGroupEntity.toGrt(ctx: viaduct.api.context.ExecutionContext, group: ExternalGroupEntity): GoogleWorkspace =
    GoogleWorkspace.Builder(ctx)
        .id(ctx.globalIDFor(GoogleWorkspace.Reflection, group.id))
        .name(group.name)
        .domain(domain)
        .createdAt(group.created_at)
        .build()
