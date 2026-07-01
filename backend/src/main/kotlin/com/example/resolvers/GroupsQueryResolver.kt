package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GroupCollection

@Resolver
class GroupsQueryResolver(
    private val postGraphileSubtreeClient: PostGraphileSubtreeClient,
) : QueryResolvers.Groups() {
    override suspend fun resolve(ctx: Context): GroupCollection =
        postGraphileSubtreeClient.fetchGroups(ctx, ctx.selections())
}
