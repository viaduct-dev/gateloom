package com.example.tenants.asana

import com.example.resolvers.*

import com.example.tenants.asana.resolverbases.AsanaProjectResolvers
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.ProviderUserView

@Resolver(objectValueFragment = "fragment _ on AsanaProject { id }")
class AsanaProjectProviderUsersResolver(
    private val viaAccessService: ViaAccessService,
) : AsanaProjectResolvers.ProviderUsers() {
    override suspend fun resolve(ctx: Context): List<ProviderUserView> {
        val externalGroupId = ctx.getObjectValue().getIdOrThrow().internalID
        val memberships = viaAccessService.getAsanaProjectMembershipsByGroup(ctx.authenticatedClient, externalGroupId)
        val groupIds = memberships.map { it.group_id }.distinct()
        return buildProviderUserViews(ctx, ctx.authenticatedClient, viaAccessService, groupIds, "asana")
    }
}
