package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.VoidPayload

@Resolver
class DeleteGroupResolver(
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.DeleteGroup() {
    override suspend fun resolve(ctx: Context): VoidPayload {
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            require(ctx.isAdmin) { "Admin required" }
            val groupId = ctx.arguments.groupId.internalID

            val group = ctx.authenticatedClient.getGroupById(groupId)
            require(group?.name != "Admins") { "The Admins group cannot be deleted" }

            // Enqueue CLEAR_ASSET jobs so external systems remove the members
            val affectedGroups = authService.getExternalGroupsAffectedByGroup(ctx.authenticatedClient, groupId)
            for (externalGroup in affectedGroups) {
                ctx.authenticatedClient.createSyncJob(
                    externalGroup.assetId, externalGroup.assetType, externalGroup.tenantName, "CLEAR_ASSET"
                )
            }

            // Delete all dependent rows then the group itself
            ctx.authenticatedClient.deleteGroupAndDependencies(groupId)
            return VoidPayload.Builder(ctx).userErrors(errors).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
            return VoidPayload.Builder(ctx).userErrors(errors).build()
        }
    }
}
