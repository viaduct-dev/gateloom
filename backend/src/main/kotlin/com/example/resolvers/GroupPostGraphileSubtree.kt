package com.example.resolvers

import viaduct.api.context.ExecutionContext
import viaduct.api.grts.GroupCollection
import viaduct.api.internal.InternalContext
import viaduct.api.select.SelectionSet
import viaduct.apiannotations.InternalApi

@OptIn(InternalApi::class)
internal suspend fun PostGraphileSubtreeClient.fetchGroups(
    ctx: ExecutionContext,
    selections: SelectionSet<GroupCollection>,
): GroupCollection {
    val data = fetch(ctx, PG_GROUP_SUBTREE, selections)
    return GroupCollection(ctx as InternalContext, data)
}

private val PG_GROUP_SUBTREE = PostGraphileSubtree(
    root = PostGraphileRoot(field = "allGroups"),
    rootTypeName = "GroupCollection",
)
