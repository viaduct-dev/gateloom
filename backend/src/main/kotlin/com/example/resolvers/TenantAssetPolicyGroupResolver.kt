package com.example.resolvers

import com.example.resolvers.resolverbases.TenantAssetPolicyResolvers
import com.example.subtree.groupRootRef
import viaduct.api.resolver.Resolver
import viaduct.api.grts.Group

@Resolver(objectValueFragment = "fragment _ on TenantAssetPolicy { id }")
class TenantAssetPolicyGroupResolver : TenantAssetPolicyResolvers.Group() {
    override suspend fun resolve(ctx: Context): Group {
        val policyId = ctx.getObjectValue().getId().internalID
        val groupId = ctx.authenticatedClient.getTenantAssetPolicyById(policyId)
            ?.group_id
            ?: error("TenantAssetPolicy not found: $policyId")
        return ctx.groupRootRef(groupId)
    }
}
