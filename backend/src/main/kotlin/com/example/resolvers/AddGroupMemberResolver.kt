package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import dev.viaduct.persistence.runtime.db.DbClient
import dev.viaduct.persistence.runtime.db.toPgGraphqlInsert
import viaduct.api.grts.AddGroupMemberPayload
import viaduct.api.grts.GroupMember
import viaduct.api.resolver.Resolver

@Resolver
class AddGroupMemberResolver(
    private val dbClient: DbClient,
) : MutationResolvers.AddGroupMember() {
    override suspend fun resolve(ctx: Context): AddGroupMemberPayload {
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            require(ctx.isAdmin) { "Admin required" }

            val input = ctx.arguments.input
            val groupId = input.groupId.internalID

            val payload: AddGroupMemberPayload = dbClient.entity<GroupMember>().insert(ctx, input.toPgGraphqlInsert())

            val affectedAssets = ctx.authenticatedClient.getExternalGroupsAffectedByGroup(groupId)
            for (asset in affectedAssets) {
                ctx.authenticatedClient.createSyncJob(asset.assetId, asset.assetType, asset.tenantName, "RECONCILE_ASSET")
            }
            return payload
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return AddGroupMemberPayload.Builder(ctx).userErrors(errors).groupMember(null).build()
    }
}
