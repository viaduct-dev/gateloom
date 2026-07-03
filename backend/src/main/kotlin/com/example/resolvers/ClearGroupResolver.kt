package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.VoidPayload

@Resolver
class ClearGroupResolver(
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.ClearGroup() {
    override suspend fun resolve(ctx: Context): VoidPayload {
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            require(ctx.isAdmin) { "Admin required" }
            val groupId = ctx.arguments.groupId.internalID
            val affectedGroups = authService.getExternalGroupsAffectedByGroup(ctx.authenticatedClient, groupId)
            for (externalGroup in affectedGroups) {
                ctx.authenticatedClient.createSyncJob(
                    externalGroup.assetId, externalGroup.assetType, externalGroup.tenantName, "CLEAR_ASSET"
                )
            }
            return VoidPayload.Builder(ctx).userErrors(errors).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
            return VoidPayload.Builder(ctx).userErrors(errors).build()
        }
    }
}
