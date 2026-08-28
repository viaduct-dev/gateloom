@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.resolvers

import com.example.resolvers.resolverbases.GroupResolvers
import com.example.subtree.externalGroupAccessRef
import com.example.subtree.groupMemberRef
import dev.viaduct.persistence.runtime.SubtreeClient
import dev.viaduct.persistence.runtime.UuidConnectionEdge
import dev.viaduct.persistence.runtime.UuidConnectionPage
import viaduct.api.grts.ExternalGroupAccess
import viaduct.api.grts.ExternalGroupAccessCollection
import viaduct.api.grts.ExternalGroupAccessEdge
import viaduct.api.grts.GroupMember
import viaduct.api.grts.GroupMemberCollection
import viaduct.api.grts.GroupMemberEdge
import viaduct.api.grts.PageInfo
import viaduct.api.FieldValue
import viaduct.api.resolver.Resolver
import viaduct.api.select.SelectionSet

@Resolver(objectValueFragment = "fragment _ on Group { id }")
class GroupMembersConnectionResolver(
    private val subtreeClient: SubtreeClient,
) : GroupResolvers.Members() {
    override suspend fun batchResolve(contexts: List<Context>): List<FieldValue<GroupMemberCollection>> {
        val requests = resolveRequests(contexts)
        val pages = loadPages(requests)
        val membersForNodes = hydrateMembers(requests, pages, ::nodeSelections)
        val membersForEdges = hydrateMembers(requests, pages, ::edgeNodeSelections)
        return requests.map { resolved ->
            val ctx = resolved.context
            val page = pages[resolved.request] ?: EMPTY_CONNECTION_PAGE
            val nodes = page.edges.map { edge ->
                membersForNodes[edge.uuidId] ?: ctx.groupMemberRef(edge.uuidId)
            }
            val edges = page.edges.map { edge ->
                GroupMemberEdge.Builder(ctx)
                    .node(membersForEdges[edge.uuidId] ?: ctx.groupMemberRef(edge.uuidId))
                    .cursor(edge.cursor)
                    .build()
            }
            FieldValue.ofValue(
                GroupMemberCollection.Builder(ctx)
                    .nodes(nodes)
                    .edges(edges)
                    .pageInfo(page.pageInfo.toGrt(ctx))
                    .build()
            )
        }
    }

    private suspend fun resolveRequests(contexts: List<Context>): List<ResolvedRequest> {
        val requests = mutableListOf<ResolvedRequest>()
        for (context in contexts) {
            requests += ResolvedRequest(context, request(context))
        }
        return requests
    }

    private suspend fun loadPages(
        requests: List<ResolvedRequest>,
    ): Map<ConnectionRequest, UuidConnectionPage> =
        requests
            .distinctBy { it.request }
            .groupBy { it.request.pagination }
            .flatMap { (pagination, entries) ->
                subtreeClient.fetchNestedUuidConnections(
                    ctx = entries.first().context,
                    parentCollectionField = "groupCollection",
                    parentIds = entries.map { it.request.groupId },
                    childCollectionField = "members",
                    first = pagination.first,
                    after = pagination.after,
                    last = pagination.last,
                    before = pagination.before,
                ).map { (groupId, page) ->
                    ConnectionRequest(groupId, pagination) to page
                }
            }
            .toMap()

    private suspend fun hydrateMembers(
        requests: List<ResolvedRequest>,
        pages: Map<ConnectionRequest, UuidConnectionPage>,
        selector: (Context) -> SelectionSet<GroupMember>?,
    ): Map<String, GroupMember> {
        val selected = requests.mapNotNull { resolved ->
            selector(resolved.context)?.takeUnless { it.isEmpty() }?.let { selections ->
                resolved to selections
            }
        }
        val hydrated = linkedMapOf<String, GroupMember>()
        selected.groupBy { it.second.toFragment().document }.values.forEach { group ->
            val firstContext = group.first().first.context
            val selections = group.first().second
            val ids = group.flatMap { pair ->
                pages[pair.first.request]?.edges?.map(UuidConnectionEdge::uuidId).orEmpty()
            }.distinct()
            hydrated += subtreeClient.fetchByUuids(
                ctx = firstContext,
                collectionField = "groupMemberCollection",
                ids = ids,
                ownedSelections = selections,
                requestedSelections = selections,
            )
        }
        return hydrated
    }

    private suspend fun request(ctx: Context): ConnectionRequest = ConnectionRequest(
        groupId = ctx.getObjectValue().getId().internalID,
        pagination = ConnectionPagination(
            first = ctx.arguments.first,
            after = ctx.arguments.after,
            last = ctx.arguments.last,
            before = ctx.arguments.before,
        ),
    )

    private data class ResolvedRequest(
        val context: Context,
        val request: ConnectionRequest,
    )

    private fun nodeSelections(ctx: Context): SelectionSet<GroupMember>? =
        if (ctx.selections().contains(GroupMemberCollection.Fields.nodes)) {
            ctx.selections().selectionSetFor(GroupMemberCollection.Fields.nodes)
        } else {
            null
        }

    private fun edgeNodeSelections(ctx: Context): SelectionSet<GroupMember>? {
        if (!ctx.selections().contains(GroupMemberCollection.Fields.edges)) return null
        val edgeSelections = ctx.selections().selectionSetFor(GroupMemberCollection.Fields.edges)
        return if (edgeSelections.contains(GroupMemberEdge.Fields.node)) {
            edgeSelections.selectionSetFor(GroupMemberEdge.Fields.node)
        } else {
            null
        }
    }
}

@Resolver(objectValueFragment = "fragment _ on Group { id }")
class GroupExternalAccessesConnectionResolver(
    private val subtreeClient: SubtreeClient,
) : GroupResolvers.ExternalAccesses() {
    override suspend fun batchResolve(
        contexts: List<Context>,
    ): List<FieldValue<ExternalGroupAccessCollection>> {
        val requests = resolveRequests(contexts)
        val pages = loadPages(requests)
        val accessesForNodes = hydrateAccesses(requests, pages, ::nodeSelections)
        val accessesForEdges = hydrateAccesses(requests, pages, ::edgeNodeSelections)
        return requests.map { resolved ->
            val ctx = resolved.context
            val page = pages[resolved.request] ?: EMPTY_CONNECTION_PAGE
            val nodes = page.edges.map { edge ->
                accessesForNodes[edge.uuidId] ?: ctx.externalGroupAccessRef(edge.uuidId)
            }
            val edges = page.edges.map { edge ->
                ExternalGroupAccessEdge.Builder(ctx)
                    .node(accessesForEdges[edge.uuidId] ?: ctx.externalGroupAccessRef(edge.uuidId))
                    .cursor(edge.cursor)
                    .build()
            }
            FieldValue.ofValue(
                ExternalGroupAccessCollection.Builder(ctx)
                    .nodes(nodes)
                    .edges(edges)
                    .pageInfo(page.pageInfo.toGrt(ctx))
                    .build()
            )
        }
    }

    private suspend fun resolveRequests(contexts: List<Context>): List<ResolvedRequest> {
        val requests = mutableListOf<ResolvedRequest>()
        for (context in contexts) {
            requests += ResolvedRequest(context, request(context))
        }
        return requests
    }

    private suspend fun loadPages(
        requests: List<ResolvedRequest>,
    ): Map<ConnectionRequest, UuidConnectionPage> =
        requests
            .distinctBy { it.request }
            .groupBy { it.request.pagination }
            .flatMap { (pagination, entries) ->
                subtreeClient.fetchNestedUuidConnections(
                    ctx = entries.first().context,
                    parentCollectionField = "groupCollection",
                    parentIds = entries.map { it.request.groupId },
                    childCollectionField = "externalAccesses",
                    first = pagination.first,
                    after = pagination.after,
                    last = pagination.last,
                    before = pagination.before,
                ).map { (groupId, page) ->
                    ConnectionRequest(groupId, pagination) to page
                }
            }
            .toMap()

    private suspend fun hydrateAccesses(
        requests: List<ResolvedRequest>,
        pages: Map<ConnectionRequest, UuidConnectionPage>,
        selector: (Context) -> SelectionSet<ExternalGroupAccess>?,
    ): Map<String, ExternalGroupAccess> {
        val selected = requests.mapNotNull { resolved ->
            selector(resolved.context)?.takeUnless { it.isEmpty() }?.let { selections ->
                resolved to selections
            }
        }
        val hydrated = linkedMapOf<String, ExternalGroupAccess>()
        selected.groupBy { it.second.toFragment().document }.values.forEach { group ->
            val firstContext = group.first().first.context
            val selections = group.first().second
            val ids = group.flatMap { pair ->
                pages[pair.first.request]?.edges?.map(UuidConnectionEdge::uuidId).orEmpty()
            }.distinct()
            hydrated += subtreeClient.fetchByUuids(
                ctx = firstContext,
                collectionField = "externalGroupAccessCollection",
                ids = ids,
                ownedSelections = selections,
                requestedSelections = selections,
            )
        }
        return hydrated
    }

    private suspend fun request(ctx: Context): ConnectionRequest = ConnectionRequest(
        groupId = ctx.getObjectValue().getId().internalID,
        pagination = ConnectionPagination(
            first = ctx.arguments.first,
            after = ctx.arguments.after,
            last = ctx.arguments.last,
            before = ctx.arguments.before,
        ),
    )

    private data class ResolvedRequest(
        val context: Context,
        val request: ConnectionRequest,
    )

    private fun nodeSelections(ctx: Context): SelectionSet<ExternalGroupAccess>? =
        if (ctx.selections().contains(ExternalGroupAccessCollection.Fields.nodes)) {
            ctx.selections().selectionSetFor(ExternalGroupAccessCollection.Fields.nodes)
        } else {
            null
        }

    private fun edgeNodeSelections(ctx: Context): SelectionSet<ExternalGroupAccess>? {
        if (!ctx.selections().contains(ExternalGroupAccessCollection.Fields.edges)) return null
        val edgeSelections = ctx.selections().selectionSetFor(ExternalGroupAccessCollection.Fields.edges)
        return if (edgeSelections.contains(ExternalGroupAccessEdge.Fields.node)) {
            edgeSelections.selectionSetFor(ExternalGroupAccessEdge.Fields.node)
        } else {
            null
        }
    }
}

private fun dev.viaduct.persistence.runtime.UuidConnectionPageInfo.toGrt(
    ctx: viaduct.api.context.ExecutionContext,
): PageInfo = PageInfo.Builder(ctx)
    .hasNextPage(hasNextPage)
    .hasPreviousPage(hasPreviousPage)
    .startCursor(startCursor)
    .endCursor(endCursor)
    .build()

private data class ConnectionPagination(
    val first: Int?,
    val after: String?,
    val last: Int?,
    val before: String?,
)

private data class ConnectionRequest(
    val groupId: String,
    val pagination: ConnectionPagination,
)

private val EMPTY_CONNECTION_PAGE = dev.viaduct.persistence.runtime.UuidConnectionPage(
    edges = emptyList(),
    pageInfo = dev.viaduct.persistence.runtime.UuidConnectionPageInfo(
        hasNextPage = false,
        hasPreviousPage = false,
        startCursor = null,
        endCursor = null,
    ),
)
