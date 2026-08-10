@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.services.GroupService
import com.example.subtree.SubtreeClient
import com.example.subtree.fetchGroup
import viaduct.api.resolver.Resolver
import viaduct.api.grts.Group

/**
 * Resolver for the group query.
 * Returns a specific group by ID if the user is a member.
 */
@Resolver
class GroupQueryResolver(
    private val groupService: GroupService,
    private val subtreeClient: SubtreeClient,
) : QueryResolvers.Group() {
    override suspend fun resolve(ctx: Context): Group? {
        val groupId = ctx.arguments.id.internalID
        groupService.getGroupById(ctx.authenticatedClient, groupId) ?: return null
        return subtreeClient.fetchGroup(ctx, groupId, ctx.ownedSelections())
    }
}
