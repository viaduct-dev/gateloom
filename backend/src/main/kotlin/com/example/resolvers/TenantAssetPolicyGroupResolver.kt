package com.example.resolvers

import com.example.resolvers.resolverbases.TenantAssetPolicyResolvers
import com.example.subtree.groupRootRef
import viaduct.api.resolver.Resolver
import viaduct.api.grts.Group

@Resolver(objectValueFragment = "fragment _ on TenantAssetPolicy { groupId }")
class TenantAssetPolicyGroupResolver : TenantAssetPolicyResolvers.Group() {
    override suspend fun resolve(ctx: Context): Group {
        val groupId = ctx.getObjectValue().getGroupId()
        return ctx.groupRootRef(groupId)
    }
}
