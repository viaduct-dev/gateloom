package com.example.resolvers

import com.example.resolvers.resolverbases.AccessRequestResolvers
import com.example.subtree.groupRootRef
import viaduct.api.grts.ExternalGroup
import viaduct.api.grts.Group
import viaduct.api.resolver.Resolver

@Resolver(objectValueFragment = "fragment _ on AccessRequest { id }")
class AccessRequestExternalGroupResolver : AccessRequestResolvers.ExternalGroup() {
    override suspend fun resolve(ctx: Context): ExternalGroup {
        val requestId = ctx.getObjectValue().getId().internalID
        val externalGroupId = ctx.authenticatedClient.getAccessRequestById(requestId)
            ?.external_group_id
            ?: error("Access request not found: $requestId")
        val entity = ctx.authenticatedClient.getExternalGroupById(externalGroupId)
            ?: error("External group not found: $externalGroupId")
        return ExternalGroup.Builder(ctx)
            .id(ctx.globalIDFor(ExternalGroup.Reflection, entity.id))
            .groupType(entity.group_type)
            .tenantName(entity.tenant_name)
            .externalId(entity.external_id)
            .name(entity.name)
            .requestable(entity.requestable)
            .createdAt(entity.created_at.toGraphQLInstant())
            .build()
    }
}

@Resolver(objectValueFragment = "fragment _ on AccessRequest { id }")
class AccessRequestGroupResolver : AccessRequestResolvers.Group() {
    override suspend fun resolve(ctx: Context): Group {
        val requestId = ctx.getObjectValue().getId().internalID
        val groupId = ctx.authenticatedClient.getAccessRequestById(requestId)
            ?.group_id
            ?: error("Access request not found: $requestId")
        return ctx.groupRootRef(groupId)
    }
}
