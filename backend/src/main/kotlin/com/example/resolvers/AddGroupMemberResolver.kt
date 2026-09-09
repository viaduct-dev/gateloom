package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import dev.viaduct.persistence.runtime.db.DbClient
import viaduct.api.grts.AddGroupMemberPayload
import viaduct.api.grts.GroupMember
import viaduct.api.resolver.Resolver
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Resolver
class AddGroupMemberResolver(
    private val dbClient: DbClient,
) : MutationResolvers.AddGroupMember() {
    override suspend fun resolve(ctx: Context): AddGroupMemberPayload {
        var groupMember: viaduct.api.grts.GroupMember? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            require(ctx.isAdmin) { "Admin required" }

            val input = ctx.arguments.input
            val groupId = input.groupId.internalID

            val mutation = dbClient.insert<GroupMember>(ctx, input)
            val memberId = mutation.getValue("records").jsonArray.single().jsonObject
                .getValue("uuidId").jsonPrimitive.content

            val affectedAssets = ctx.authenticatedClient.getExternalGroupsAffectedByGroup(groupId)
            for (asset in affectedAssets) {
                ctx.authenticatedClient.createSyncJob(asset.assetId, asset.assetType, asset.tenantName, "RECONCILE_ASSET")
            }

            groupMember = ctx.nodeRef(
                ctx.globalIDFor(GroupMember.Reflection, memberId),
            )
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return AddGroupMemberPayload.Builder(ctx).userErrors(errors).groupMember(groupMember).build()
    }
}
