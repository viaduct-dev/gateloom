package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.GroupService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GroupMember
import viaduct.api.grts.Person

@Resolver
class AddGroupMemberResolver(
    private val groupService: GroupService) : MutationResolvers.AddGroupMember() {
    override suspend fun resolve(ctx: Context): GroupMember {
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
            .createdAt("")
            .build()

        return GroupMember.Builder(ctx)
            .id(memberEntity.id)
            .person(personGrt)
            .joinedAt(memberEntity.joined_at)
            .build()
    }
}
