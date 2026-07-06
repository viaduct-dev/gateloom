package com.example.subtree

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import viaduct.api.context.ExecutionContext
import viaduct.api.context.ResolverExecutionContext
import viaduct.api.grts.Group
import viaduct.api.grts.GroupCollection
import viaduct.api.grts.Query
import viaduct.api.grts.Query_Group_Arguments
import viaduct.api.select.SelectionSet
import viaduct.apiannotations.ExperimentalApi

suspend fun SubtreeClient.fetchGroups(
    ctx: ExecutionContext,
    selections: SelectionSet<GroupCollection>,
): GroupCollection = fetch(ctx, GROUP_SUBTREE, selections)

suspend fun SubtreeClient.fetchGroup(
    ctx: ExecutionContext,
    groupId: String,
    selections: SelectionSet<Group>,
): Group = fetch(ctx, groupSubtree(groupId), selections)

@OptIn(ExperimentalApi::class)
fun ResolverExecutionContext<Query>.groupRootRef(groupId: String): Group =
    rootFieldRef(
        Query.Fields.group,
        Query_Group_Arguments.Builder(this)
            .id(globalIDFor(Group.Reflection, groupId))
            .build(),
    )

private val GROUP_SUBTREE = Subtree(root = SubtreeRoot(field = "allGroups"))

private fun groupSubtree(groupId: String) = Subtree(
    root = SubtreeRoot(
        field = "groupById",
        arguments = "(id: \$id)",
        variableDefinitions = "\$id: UUID!",
        variables = buildJsonObject { put("id", groupId) },
    ),
)
