@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.subtree.SubtreeClient
import com.example.subtree.fetchGroups
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GroupCollection

@Resolver
class GroupsQueryResolver(
    private val subtreeClient: SubtreeClient,
) : QueryResolvers.Groups() {
    override suspend fun resolve(ctx: Context): GroupCollection =
        subtreeClient.fetchGroups(ctx, ctx.ownedSelections())
}
