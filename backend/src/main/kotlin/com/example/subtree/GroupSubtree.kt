package com.example.subtree

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import viaduct.api.context.ExecutionContext
import viaduct.api.context.ResolverExecutionContext
import viaduct.api.grts.Group
import viaduct.api.grts.GroupCollection
import viaduct.api.grts.Query
import viaduct.api.grts.Query_Group_Arguments
import viaduct.api.select.OutputSelectionFragment
import viaduct.apiannotations.ExperimentalApi

suspend fun SubtreeClient.fetchGroups(
    ctx: ExecutionContext,
    fragment: OutputSelectionFragment<GroupCollection>,
): GroupCollection = fetch(ctx, GROUP_SUBTREE, fragment)

suspend fun SubtreeClient.fetchGroup(
    ctx: ExecutionContext,
    groupId: String,
    fragment: OutputSelectionFragment<Group>,
): Group = fetch(ctx, groupSubtree(groupId), fragment)

@OptIn(ExperimentalApi::class)
fun ResolverExecutionContext<Query>.groupRootRef(groupId: String): Group =
    rootFieldRef(
        Query.Fields.group,
        Query_Group_Arguments.Builder(this)
            .id(globalIDFor(Group.Reflection, groupId))
            .build(),
    )

// pg_graphql's root query field for a table renamed to "Group" is "groupCollection" (the
// table-name-derived, lowerCamelCase root field pg_graphql generates for every exposed table).
private val GROUP_SUBTREE = Subtree(root = SubtreeRoot(field = "groupCollection"))

// pg_graphql has no dedicated "by id" field — a single-row lookup is a groupCollection query
// filtered by the real UUID primary key (uuidId, from the encode_node_ids migration's _uuid_id
// column), wrapped by SubtreeClient into the edges/node shape a single Group fragment expects.
private fun groupSubtree(groupId: String) = Subtree(
    root = SubtreeRoot(
        field = "groupCollection",
        arguments = "(filter: {uuidId: {eq: \$id}})",
        variableDefinitions = "\$id: UUID!",
        variables = buildJsonObject { put("id", groupId) },
        singleViaFilteredCollection = true,
    ),
)
