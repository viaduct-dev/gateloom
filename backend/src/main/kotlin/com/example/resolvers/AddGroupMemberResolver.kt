package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.GroupService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.AddGroupMemberPayload
import viaduct.api.grts.Person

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

            val personEntity = ctx.authenticatedClient.getPersonById(personId)
            val personGrt = personEntity?.toGrt(ctx) ?: Person.Builder(ctx)
                .id(ctx.globalIDFor(Person.Reflection, personId))
                .createdAt(java.time.Instant.EPOCH)
                .build()

            groupMember = viaduct.api.grts.GroupMember.Builder(ctx)
                .id(memberEntity.id)
                .person(personGrt)
                .joinedAt(memberEntity.joined_at.toGraphQLInstant())
                .build()
            return AddGroupMemberPayload.Builder(ctx).userErrors(errors).groupMember(groupMember).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
            return AddGroupMemberPayload.Builder(ctx).userErrors(errors).build()
        }
    }
}
