package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.GroupService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.RemoveGroupMemberPayload

@Resolver
class RemoveGroupMemberResolver(
    private val groupService: GroupService) : MutationResolvers.RemoveGroupMember() {
    override suspend fun resolve(ctx: Context): RemoveGroupMemberPayload {
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            val input = ctx.arguments.input
            val groupId = input.groupId.internalID
            val targetPersonId = input.personId.internalID

            // Allow self-removal; otherwise require admin
            val currentPerson = ctx.currentPerson()
            val isSelf = currentPerson?.id == targetPersonId
            require(ctx.isAdmin || isSelf) { "Admin required, or you may only remove yourself" }

            val affectedAssets = ctx.authenticatedClient.getExternalGroupsAffectedByGroup(groupId)

            groupService.removeGroupMember(
                authenticatedClient = ctx.authenticatedClient,
                groupId = groupId,
                personId = input.personId.internalID
            )

            for (asset in affectedAssets) {
                ctx.authenticatedClient.createSyncJob(asset.assetId, asset.assetType, asset.tenantName, "RECONCILE_ASSET")
            }
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return RemoveGroupMemberPayload.Builder(ctx).userErrors(errors).build()
    }
}
