package com.example.resolvers

import viaduct.api.context.ExecutionContext
import viaduct.api.context.ResolverExecutionContext
import viaduct.api.grts.Group
import viaduct.api.grts.GroupCollection
import viaduct.api.grts.Query
import viaduct.api.grts.Query_Group_Arguments
import viaduct.api.internal.InternalContext
import viaduct.api.select.SelectionSet
import viaduct.apiannotations.InternalApi
import viaduct.apiannotations.ExperimentalApi
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@OptIn(InternalApi::class)
internal suspend fun PostGraphileSubtreeClient.fetchGroups(
    ctx: ExecutionContext,
    selections: SelectionSet<GroupCollection>,
): GroupCollection {
    val data = fetch(ctx, PG_GROUP_SUBTREE, selections)
    return GroupCollection(ctx as InternalContext, data)
}

@OptIn(InternalApi::class)
internal suspend fun PostGraphileSubtreeClient.fetchGroup(
    ctx: ExecutionContext,
    groupId: String,
    selections: SelectionSet<Group>,
): Group {
    val data = fetch(ctx, groupSubtree(groupId), selections)
    return Group(ctx as InternalContext, data)
}

@OptIn(ExperimentalApi::class)
internal fun ResolverExecutionContext<Query>.groupRootRef(groupId: String): Group =
    rootFieldRef(
        Query.Fields.group,
        Query_Group_Arguments.Builder(this)
            .id(globalIDFor(Group.Reflection, groupId))
            .build(),
    )

private val PG_GROUP_SUBTREE = PostGraphileSubtree(
    root = PostGraphileRoot(field = "allGroups"),
    rootTypeName = "GroupCollection",
)

private fun groupSubtree(groupId: String) = PostGraphileSubtree(
    root = PostGraphileRoot(
        field = "groupById",
        arguments = "(id: \$id)",
        variableDefinitions = "\$id: UUID!",
        variables = buildJsonObject { put("id", groupId) },
    ),
    rootTypeName = "Group",
)
