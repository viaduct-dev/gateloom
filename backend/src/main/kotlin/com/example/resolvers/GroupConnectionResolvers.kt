@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.resolvers

import com.example.resolvers.resolverbases.GroupResolvers
import com.example.subtree.externalGroupAccessRef
import com.example.subtree.groupMemberRef
import dev.viaduct.persistence.runtime.SubtreeClient
import dev.viaduct.persistence.runtime.UuidConnectionEdge
import dev.viaduct.persistence.runtime.UuidConnectionPage
import viaduct.api.FieldValue
import viaduct.api.context.ResolverExecutionContext
import viaduct.api.grts.ExternalGroupAccess
import viaduct.api.grts.ExternalGroupAccessCollection
import viaduct.api.grts.ExternalGroupAccessEdge
import viaduct.api.grts.GroupMember
import viaduct.api.grts.GroupMemberCollection
import viaduct.api.grts.GroupMemberEdge
import viaduct.api.resolver.Resolver
import viaduct.api.select.SelectionSet
import viaduct.api.types.Query

@Resolver(objectValueFragment = "fragment _ on Group { id }")
class GroupMembersConnectionResolver(
    subtreeClient: SubtreeClient,
) : GroupResolvers.Members() {
    private val pageLoader = NestedConnectionPageLoader(subtreeClient)
    private val nodeHydrator = ConnectionNodeHydrator(subtreeClient)

    override suspend fun batchResolve(contexts: List<Context>): List<FieldValue<GroupMemberCollection>> {
        val requests = buildList { contexts.forEach { add(resolvedRequest(it)) } }
        val pages = pageLoader.load(requests.map { it.request }, "members")
        val members = hydrateNodes(requests, pages)
        return requests.map { resolved ->
            val context = resolved.context
            val page = pages[resolved.request] ?: EMPTY_CONNECTION_PAGE
            val nodes = page.edges.map { edge ->
                members[edge.uuidId] ?: context.groupMemberRef(edge.uuidId)
            }
            val edges = page.edges.map { edge ->
                GroupMemberEdge.Builder(context)
                    .node(members[edge.uuidId] ?: context.groupMemberRef(edge.uuidId))
                    .cursor(edge.cursor)
                    .build()
            }
            FieldValue.ofValue(
                GroupMemberCollection.Builder(context)
                    .nodes(nodes)
                    .edges(edges)
                    .pageInfo(page.pageInfo.toGrt(context))
                    .build(),
            )
        }
    }

    private suspend fun hydrateNodes(
        requests: List<ResolvedConnectionRequest<Context>>,
        pages: Map<NestedConnectionRequest, UuidConnectionPage>,
    ): Map<String, GroupMember> =
        nodeHydrator.hydrate(
            requests.map { request ->
                NodeHydrationRequest(
                    context = request.context,
                    ids = pages[request.request]?.edges?.map(UuidConnectionEdge::uuidId).orEmpty(),
                    selections =
                        listOf(
                            nodeSelections(request.context),
                            edgeNodeSelections(request.context),
                        ),
                )
            },
            collectionField = "groupMemberCollection",
        )

    private suspend fun resolvedRequest(context: Context): ResolvedConnectionRequest<Context> =
        ResolvedConnectionRequest(
            context = context,
            request =
                NestedConnectionRequest(
                    parentId = context.getObjectValue().getId().internalID,
                    context = context,
                    pagination =
                        ConnectionPagination(
                            first = context.arguments.first,
                            after = context.arguments.after,
                            last = context.arguments.last,
                            before = context.arguments.before,
                        ),
                ),
        )

    private fun nodeSelections(context: Context): SelectionSet<GroupMember>? =
        if (context.selections().contains(GroupMemberCollection.Fields.nodes)) {
            context.selections().selectionSetFor(GroupMemberCollection.Fields.nodes)
        } else {
            null
        }

    private fun edgeNodeSelections(context: Context): SelectionSet<GroupMember>? {
        if (!context.selections().contains(GroupMemberCollection.Fields.edges)) return null
        val edgeSelections = context.selections().selectionSetFor(GroupMemberCollection.Fields.edges)
        return if (edgeSelections.contains(GroupMemberEdge.Fields.node)) {
            edgeSelections.selectionSetFor(GroupMemberEdge.Fields.node)
        } else {
            null
        }
    }
}

@Resolver(objectValueFragment = "fragment _ on Group { id }")
class GroupExternalAccessesConnectionResolver(
    subtreeClient: SubtreeClient,
) : GroupResolvers.ExternalAccesses() {
    private val pageLoader = NestedConnectionPageLoader(subtreeClient)
    private val nodeHydrator = ConnectionNodeHydrator(subtreeClient)

    override suspend fun batchResolve(
        contexts: List<Context>,
    ): List<FieldValue<ExternalGroupAccessCollection>> {
        val requests = buildList { contexts.forEach { add(resolvedRequest(it)) } }
        val pages =
            pageLoader.load(
                requests.map { it.request },
                "externalAccesses",
            )
        val accesses = hydrateNodes(requests, pages)
        return requests.map { resolved ->
            val context = resolved.context
            val page = pages[resolved.request] ?: EMPTY_CONNECTION_PAGE
            val nodes = page.edges.map { edge ->
                accesses[edge.uuidId] ?: context.externalGroupAccessRef(edge.uuidId)
            }
            val edges = page.edges.map { edge ->
                ExternalGroupAccessEdge.Builder(context)
                    .node(accesses[edge.uuidId] ?: context.externalGroupAccessRef(edge.uuidId))
                    .cursor(edge.cursor)
                    .build()
            }
            FieldValue.ofValue(
                ExternalGroupAccessCollection.Builder(context)
                    .nodes(nodes)
                    .edges(edges)
                    .pageInfo(page.pageInfo.toGrt(context))
                    .build(),
            )
        }
    }

    private suspend fun hydrateNodes(
        requests: List<ResolvedConnectionRequest<Context>>,
        pages: Map<NestedConnectionRequest, UuidConnectionPage>,
    ): Map<String, ExternalGroupAccess> =
        nodeHydrator.hydrate(
            requests.map { request ->
                NodeHydrationRequest(
                    context = request.context,
                    ids = pages[request.request]?.edges?.map(UuidConnectionEdge::uuidId).orEmpty(),
                    selections =
                        listOf(
                            nodeSelections(request.context),
                            edgeNodeSelections(request.context),
                        ),
                )
            },
            collectionField = "externalGroupAccessCollection",
        )

    private suspend fun resolvedRequest(context: Context): ResolvedConnectionRequest<Context> =
        ResolvedConnectionRequest(
            context = context,
            request =
                NestedConnectionRequest(
                    parentId = context.getObjectValue().getId().internalID,
                    context = context,
                    pagination =
                        ConnectionPagination(
                            first = context.arguments.first,
                            after = context.arguments.after,
                            last = context.arguments.last,
                            before = context.arguments.before,
                        ),
                ),
        )

    private fun nodeSelections(context: Context): SelectionSet<ExternalGroupAccess>? =
        if (context.selections().contains(ExternalGroupAccessCollection.Fields.nodes)) {
            context.selections().selectionSetFor(ExternalGroupAccessCollection.Fields.nodes)
        } else {
            null
        }

    private fun edgeNodeSelections(context: Context): SelectionSet<ExternalGroupAccess>? {
        if (!context.selections().contains(ExternalGroupAccessCollection.Fields.edges)) return null
        val edgeSelections = context.selections().selectionSetFor(ExternalGroupAccessCollection.Fields.edges)
        return if (edgeSelections.contains(ExternalGroupAccessEdge.Fields.node)) {
            edgeSelections.selectionSetFor(ExternalGroupAccessEdge.Fields.node)
        } else {
            null
        }
    }
}

private data class ResolvedConnectionRequest<C>(
    val context: C,
    val request: NestedConnectionRequest,
) where C : ResolverExecutionContext<out Query>
