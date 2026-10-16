package com.example.tenants.core

import com.example.resolvers.*

import com.example.buildUserError
import com.example.tenants.core.resolverbases.MutationResolvers
import com.example.services.GroupService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.AddGroupMemberPayload
import viaduct.api.grts.GroupMember

@Resolver
class AddGroupMemberResolver(
    private val groupService: GroupService) : MutationResolvers.AddGroupMember() {
    override suspend fun resolve(ctx: Context): AddGroupMemberPayload {
        var groupMember: viaduct.api.grts.GroupMember? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            require(ctx.isAdmin) { "Admin required" }

            val input = ctx.arguments.input
            val groupId = input.groupId.internalID
            val personId = input.personId.internalID

            val memberEntity = groupService.addGroupMember(
                authenticatedClient = ctx.authenticatedClient,
                groupId = groupId,
                personId = personId
            )

            val affectedAssets = ctx.authenticatedClient.getExternalGroupsAffectedByGroup(groupId)
            for (asset in affectedAssets) {
                ctx.authenticatedClient.createSyncJob(asset.assetId, asset.assetType, asset.tenantName, "RECONCILE_ASSET")
            }

            groupMember = ctx.ref(
                ctx.globalIDFor(GroupMember.Reflection, memberEntity.id),
            )
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return AddGroupMemberPayload.Builder(ctx).userErrors(errors).groupMember(groupMember).build()
    }
}
