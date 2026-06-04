package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver

@Resolver
class ClearGroupResolver(
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.ClearGroup() {
    override suspend fun resolve(ctx: Context): Boolean {
        require(ctx.isAdmin) { "Admin required" }
        val groupId = ctx.arguments.groupId.internalID
        val affectedGroups = authService.getExternalGroupsAffectedByGroup(ctx.authenticatedClient, groupId)
        for (externalGroup in affectedGroups) {
            ctx.authenticatedClient.createSyncJob(
                externalGroup.assetId, externalGroup.assetType, externalGroup.tenantName, "CLEAR_ASSET"
            )
        }
        return true
    }
}
