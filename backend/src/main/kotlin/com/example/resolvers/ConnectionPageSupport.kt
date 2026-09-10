@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.resolvers

import dev.viaduct.persistence.runtime.connection.UuidConnectionPage
import dev.viaduct.persistence.runtime.connection.UuidConnectionPageInfo
import dev.viaduct.persistence.runtime.db.DbClient
import viaduct.api.context.ExecutionContext
import viaduct.api.grts.PageInfo

internal class NestedConnectionPageLoader(
    private val dbClient: DbClient,
) {
    suspend fun load(
        requests: List<NestedConnectionRequest>,
        childCollectionField: String,
    ): Map<NestedConnectionRequest, UuidConnectionPage> =
        requests
            .distinct()
            .groupBy(NestedConnectionRequest::pagination)
            .flatMap { (pagination, entries) ->
                dbClient.fetchNestedUuidConnections(
                    ctx = entries.first().context,
                    parentCollectionField = "groupCollection",
                    parentIds = entries.map(NestedConnectionRequest::parentId),
                    childCollectionField = childCollectionField,
                    first = pagination.first,
                    after = pagination.after,
                    last = pagination.last,
                    before = pagination.before,
                ).map { (parentId, page) ->
                    NestedConnectionRequest(parentId, pagination, entries.first().context) to page
                }
            }.toMap()
}

internal data class NestedConnectionRequest(
    val parentId: String,
    val pagination: ConnectionPagination,
    val context: ExecutionContext,
) {
    override fun equals(other: Any?): Boolean =
        other is NestedConnectionRequest &&
            parentId == other.parentId &&
            pagination == other.pagination

    override fun hashCode(): Int = 31 * parentId.hashCode() + pagination.hashCode()
}

internal data class ConnectionPagination(
    val first: Int?,
    val after: String?,
    val last: Int?,
    val before: String?,
)

internal fun UuidConnectionPageInfo.toGrt(ctx: ExecutionContext): PageInfo =
    PageInfo.Builder(ctx)
        .hasNextPage(hasNextPage)
        .hasPreviousPage(hasPreviousPage)
        .startCursor(startCursor)
        .endCursor(endCursor)
        .build()

internal val EMPTY_CONNECTION_PAGE =
    UuidConnectionPage(
        edges = emptyList(),
        pageInfo =
            UuidConnectionPageInfo(
                hasNextPage = false,
                hasPreviousPage = false,
                startCursor = null,
                endCursor = null,
            ),
    )
