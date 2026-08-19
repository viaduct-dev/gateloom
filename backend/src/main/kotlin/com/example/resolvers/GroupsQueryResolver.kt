@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.subtree.groupRef
import dev.viaduct.persistence.runtime.SubtreeClient
import viaduct.api.grts.GroupCollection
import viaduct.api.resolver.Resolver

@Resolver
class GroupsQueryResolver(
    private val subtreeClient: SubtreeClient,
) : QueryResolvers.Groups() {
    override suspend fun resolve(ctx: Context): GroupCollection {
        if (!ctx.selections().contains(GroupCollection.Fields.nodes)) {
            return GroupCollection.Builder(ctx).nodes(emptyList()).build()
        }
        val groups = subtreeClient.fetchUuidIds(ctx, "groupCollection").map(ctx::groupRef)
        return GroupCollection.Builder(ctx).nodes(groups).build()
    }
}
