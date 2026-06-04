package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.GroupService
import viaduct.api.resolver.Resolver

@Resolver
class RemoveGroupMemberResolver(
    private val groupService: GroupService) : MutationResolvers.RemoveGroupMember() {
    override suspend fun resolve(ctx: Context): Boolean {
        require(ctx.isAdmin) { "Admin required" }

        val input = ctx.arguments.input
        val groupId = input.groupId.internalID

        val affectedAssets = ctx.authenticatedClient.getExternalGroupsAffectedByGroup(groupId)

        val result = groupService.removeGroupMember(
            authenticatedClient = ctx.authenticatedClient,
            groupId = groupId,
            personId = input.personId.internalID
        )

        for (asset in affectedAssets) {
            ctx.authenticatedClient.createSyncJob(asset.assetId, asset.assetType, asset.tenantName, "RECONCILE_ASSET")
        }

        return result
    }
}
