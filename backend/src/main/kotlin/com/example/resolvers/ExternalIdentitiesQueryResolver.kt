@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.subtree.externalIdentityRef
import dev.viaduct.persistence.runtime.SubtreeClient
import viaduct.api.grts.ExternalIdentity
import viaduct.api.grts.ExternalIdentityCollection
import viaduct.api.grts.ExternalIdentityEdge
import viaduct.api.grts.PageInfo
import viaduct.api.resolver.Resolver
import viaduct.api.select.SelectionSet

/**
 * Loads the complete identity roster in one subtree query for the admin people view.
 * The client groups the returned identities by person instead of fetching once per row.
 */
@Resolver
class ExternalIdentitiesQueryResolver(
    private val subtreeClient: SubtreeClient,
) : QueryResolvers.ExternalIdentities() {
    override suspend fun resolve(ctx: Context): ExternalIdentityCollection {
        require(ctx.isAdmin) { "Admin required" }
        if (!ctx.selections().contains(ExternalIdentityCollection.Fields.nodes) &&
            !ctx.selections().contains(ExternalIdentityCollection.Fields.edges) &&
            !ctx.selections().contains(ExternalIdentityCollection.Fields.pageInfo)
        ) {
            return ExternalIdentityCollection.Builder(ctx).nodes(emptyList()).build()
        }

        val page = subtreeClient.fetchUuidConnection(
            ctx = ctx,
            collectionField = "externalIdentityCollection",
            first = ctx.arguments.first,
            after = ctx.arguments.after,
            last = ctx.arguments.last,
            before = ctx.arguments.before,
        )
        val ids = page.edges.map { it.uuidId }
        val identitiesForNodes = hydrateIdentities(ctx, ids, nodeSelections(ctx))
        val identitiesForEdges = hydrateIdentities(ctx, ids, edgeNodeSelections(ctx))
        val nodes = page.edges.map { edge ->
            identitiesForNodes[edge.uuidId] ?: ctx.externalIdentityRef(edge.uuidId)
        }
        val edges = page.edges.map { edge ->
            ExternalIdentityEdge.Builder(ctx)
                .node(identitiesForEdges[edge.uuidId] ?: ctx.externalIdentityRef(edge.uuidId))
                .cursor(edge.cursor)
                .build()
        }
        val pageInfo = PageInfo.Builder(ctx)
            .hasNextPage(page.pageInfo.hasNextPage)
            .hasPreviousPage(page.pageInfo.hasPreviousPage)
            .startCursor(page.pageInfo.startCursor)
            .endCursor(page.pageInfo.endCursor)
            .build()
        return ExternalIdentityCollection.Builder(ctx)
            .nodes(nodes)
            .edges(edges)
            .pageInfo(pageInfo)
            .build()
    }

    private suspend fun hydrateIdentities(
        ctx: Context,
        ids: List<String>,
        selections: SelectionSet<ExternalIdentity>?,
    ): Map<String, ExternalIdentity> {
        if (ids.isEmpty() || selections == null || selections.isEmpty()) return emptyMap()
        return subtreeClient.fetchByUuids(
            ctx = ctx,
            collectionField = "externalIdentityCollection",
            ids = ids,
            ownedSelections = selections,
            requestedSelections = selections,
        )
    }

    private fun nodeSelections(ctx: Context): SelectionSet<ExternalIdentity>? =
        if (ctx.selections().contains(ExternalIdentityCollection.Fields.nodes)) {
            ctx.selections().selectionSetFor(ExternalIdentityCollection.Fields.nodes)
        } else {
            null
        }

    private fun edgeNodeSelections(ctx: Context): SelectionSet<ExternalIdentity>? {
        if (!ctx.selections().contains(ExternalIdentityCollection.Fields.edges)) return null
        val edgeSelections = ctx.selections().selectionSetFor(ExternalIdentityCollection.Fields.edges)
        return if (edgeSelections.contains(ExternalIdentityEdge.Fields.node)) {
            edgeSelections.selectionSetFor(ExternalIdentityEdge.Fields.node)
        } else {
            null
        }
    }
}
