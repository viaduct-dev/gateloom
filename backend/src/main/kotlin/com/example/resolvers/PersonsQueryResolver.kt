@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.subtree.personRef
import dev.viaduct.persistence.runtime.SubtreeClient
import viaduct.api.resolver.Resolver
import viaduct.api.grts.PageInfo
import viaduct.api.grts.Person
import viaduct.api.grts.PersonCollection
import viaduct.api.grts.PersonEdge
import viaduct.api.select.SelectionSet

@Resolver
class PersonsQueryResolver(
    private val subtreeClient: SubtreeClient,
) : QueryResolvers.Persons() {
    override suspend fun resolve(ctx: Context): PersonCollection {
        require(ctx.isAdmin) { "Admin required" }
        if (!ctx.selections().contains(PersonCollection.Fields.nodes) &&
            !ctx.selections().contains(PersonCollection.Fields.edges) &&
            !ctx.selections().contains(PersonCollection.Fields.pageInfo)
        ) {
            return PersonCollection.Builder(ctx).nodes(emptyList()).build()
        }

        val page = subtreeClient.fetchUuidConnection(
            ctx = ctx,
            collectionField = "personCollection",
            first = ctx.arguments.first,
            after = ctx.arguments.after,
            last = ctx.arguments.last,
            before = ctx.arguments.before,
        )
        val ids = page.edges.map { it.uuidId }
        val peopleForNodes = hydratePeople(ctx, ids, nodeSelections(ctx))
        val peopleForEdges = hydratePeople(ctx, ids, edgeNodeSelections(ctx))
        val nodes = page.edges.map { edge ->
            peopleForNodes[edge.uuidId] ?: ctx.personRef(edge.uuidId)
        }
        val edges = page.edges.map { edge ->
            PersonEdge.Builder(ctx)
                .node(peopleForEdges[edge.uuidId] ?: ctx.personRef(edge.uuidId))
                .cursor(edge.cursor)
                .build()
        }
        val pageInfo = PageInfo.Builder(ctx)
            .hasNextPage(page.pageInfo.hasNextPage)
            .hasPreviousPage(page.pageInfo.hasPreviousPage)
            .startCursor(page.pageInfo.startCursor)
            .endCursor(page.pageInfo.endCursor)
            .build()
        return PersonCollection.Builder(ctx)
            .nodes(nodes)
            .edges(edges)
            .pageInfo(pageInfo)
            .build()
    }

    private suspend fun hydratePeople(
        ctx: Context,
        ids: List<String>,
        selections: SelectionSet<Person>?,
    ): Map<String, Person> {
        if (ids.isEmpty() || selections == null || selections.isEmpty()) return emptyMap()
        return subtreeClient.fetchByUuids(
            ctx = ctx,
            collectionField = "personCollection",
            ids = ids,
            ownedSelections = selections,
            requestedSelections = selections,
        )
    }

    private fun nodeSelections(ctx: Context): SelectionSet<Person>? =
        if (ctx.selections().contains(PersonCollection.Fields.nodes)) {
            ctx.selections().selectionSetFor(PersonCollection.Fields.nodes)
        } else {
            null
        }

    private fun edgeNodeSelections(ctx: Context): SelectionSet<Person>? {
        if (!ctx.selections().contains(PersonCollection.Fields.edges)) return null
        val edgeSelections = ctx.selections().selectionSetFor(PersonCollection.Fields.edges)
        return if (edgeSelections.contains(PersonEdge.Fields.node)) {
            edgeSelections.selectionSetFor(PersonEdge.Fields.node)
        } else {
            null
        }
    }
}
