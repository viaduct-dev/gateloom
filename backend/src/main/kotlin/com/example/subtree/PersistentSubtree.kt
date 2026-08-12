package com.example.subtree

import viaduct.api.context.ResolverExecutionContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import viaduct.api.select.SelectionSet
import viaduct.api.types.CompositeOutput
import viaduct.api.types.NodeObject
import viaduct.api.types.Query

suspend fun <T> SubtreeClient.fetchByUuid(
    ctx: ResolverExecutionContext<out Query>,
    collectionField: String,
    id: String,
    ownedSelections: SelectionSet<T>,
    requestedSelections: SelectionSet<T>,
): T where T : CompositeOutput, T : NodeObject = fetchNode(
    ctx,
    Subtree(
        root = SubtreeRoot(
            field = collectionField,
            arguments = "(filter: {uuidId: {eq: \$id}})",
            variableDefinitions = "\$id: UUID!",
            variables = buildJsonObject { put("id", id) },
            singleViaFilteredCollection = true,
        ),
    ),
    ownedSelections,
    requestedSelections,
)
