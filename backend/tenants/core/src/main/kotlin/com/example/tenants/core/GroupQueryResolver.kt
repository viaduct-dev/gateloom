@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.tenants.core

import com.example.resolvers.*

import com.example.tenants.core.resolverbases.QueryResolvers
import com.example.services.GroupService
import com.example.db.groupRef
import viaduct.api.resolver.Resolver
import viaduct.api.grts.Group

/**
 * Resolver for the group query.
 * Returns a specific group by ID if the user is a member.
 */
@Resolver
class GroupQueryResolver(
    private val groupService: GroupService,
) : QueryResolvers.Group() {
    override suspend fun resolve(ctx: Context): Group? {
        val groupId = ctx.arguments.id.internalID
        groupService.getGroupById(ctx.authenticatedClient, groupId) ?: return null
        return ctx.groupRef(groupId)
    }
}
