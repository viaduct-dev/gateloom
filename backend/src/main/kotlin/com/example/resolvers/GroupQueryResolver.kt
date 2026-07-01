package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.services.GroupService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.Group

/**
 * Resolver for the group query.
 * Returns a specific group by ID if the user is a member.
 */
@Resolver
class GroupQueryResolver(
    private val groupService: GroupService
) : QueryResolvers.Group() {
    override suspend fun resolve(ctx: Context): Group? {
        val groupEntity = groupService.getGroupById(ctx.authenticatedClient, ctx.arguments.id.internalID) ?: return null
        return listOf(groupEntity).toGroupNodes(ctx).first()
    }
}
