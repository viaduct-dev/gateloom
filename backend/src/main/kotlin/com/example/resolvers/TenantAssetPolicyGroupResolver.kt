package com.example.resolvers

import com.example.resolvers.resolverbases.TenantAssetPolicyResolvers
import com.example.services.GroupService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.Group

@Resolver(objectValueFragment = "fragment _ on TenantAssetPolicy { groupId }")
class TenantAssetPolicyGroupResolver(
    private val groupService: GroupService
) : TenantAssetPolicyResolvers.Group() {
    override suspend fun resolve(ctx: Context): Group {
        val groupId = ctx.getObjectValue().getGroupId()
        val entity = groupService.getGroupById(ctx.authenticatedClient, groupId)
            ?: error("Group not found: $groupId")
        return listOf(entity).toGroupNodes(ctx).first()
    }
}
