@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.subtree.groupRef
import dev.viaduct.persistence.runtime.SubtreeClient
import viaduct.api.grts.GroupCollection
import viaduct.api.grts.GroupEdge
import viaduct.api.grts.PageInfo
import viaduct.api.resolver.Resolver
import viaduct.api.select.SelectionSet
import viaduct.api.grts.Group

@Resolver
class GroupsQueryResolver(
    private val subtreeClient: SubtreeClient,
) : QueryResolvers.Groups() {
    override suspend fun resolve(ctx: Context): GroupCollection {
        if (!ctx.selections().contains(GroupCollection.Fields.nodes) &&
            !ctx.selections().contains(GroupCollection.Fields.edges) &&
            !ctx.selections().contains(GroupCollection.Fields.pageInfo)
        ) {
            return GroupCollection.Builder(ctx).nodes(emptyList()).build()
        }
        val page = subtreeClient.fetchUuidConnection(
            ctx = ctx,
            collectionField = "groupCollection",
            first = ctx.arguments.first,
            after = ctx.arguments.after,
            last = ctx.arguments.last,
            before = ctx.arguments.before,
        )
        val ids = page.edges.map { it.uuidId }
        val groupsForNodes = hydrateGroups(ctx, ids, nodeSelections(ctx))
        val groupsForEdges = hydrateGroups(ctx, ids, edgeNodeSelections(ctx))
        val nodes = page.edges.map { edge ->
            groupsForNodes[edge.uuidId] ?: ctx.groupRef(edge.uuidId)
        }
        val edges = page.edges.mapIndexed { index, edge ->
            GroupEdge.Builder(ctx)
                .node(groupsForEdges[edge.uuidId] ?: ctx.groupRef(edge.uuidId))
                .cursor(edge.cursor)
                .build()
        }
        val pageInfo = PageInfo.Builder(ctx)
            .hasNextPage(page.pageInfo.hasNextPage)
            .hasPreviousPage(page.pageInfo.hasPreviousPage)
            .startCursor(page.pageInfo.startCursor)
            .endCursor(page.pageInfo.endCursor)
            .build()
        return GroupCollection.Builder(ctx)
            .nodes(nodes)
            .edges(edges)
            .pageInfo(pageInfo)
            .build()
    }

    private suspend fun hydrateGroups(
        ctx: Context,
        ids: List<String>,
        selections: SelectionSet<Group>?,
    ): Map<String, Group> {
        if (ids.isEmpty() || selections == null || selections.isEmpty()) return emptyMap()
        return subtreeClient.fetchByUuids(
            ctx = ctx,
            collectionField = "groupCollection",
            ids = ids,
            ownedSelections = selections,
            requestedSelections = selections,
        )
    }

    private fun nodeSelections(ctx: Context): SelectionSet<Group>? =
        if (ctx.selections().contains(GroupCollection.Fields.nodes)) {
            ctx.selections().selectionSetFor(GroupCollection.Fields.nodes)
        } else {
            null
        }

    private fun edgeNodeSelections(ctx: Context): SelectionSet<Group>? {
        if (!ctx.selections().contains(GroupCollection.Fields.edges)) return null
        val edgeSelections = ctx.selections().selectionSetFor(GroupCollection.Fields.edges)
        return if (edgeSelections.contains(GroupEdge.Fields.node)) {
            edgeSelections.selectionSetFor(GroupEdge.Fields.node)
        } else {
            null
        }
    }
}
