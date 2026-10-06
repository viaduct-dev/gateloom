@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.resolvers

import com.example.resolvers.resolverbases.GroupResolvers
import dev.viaduct.persistence.runtime.db.DbClient
import dev.viaduct.persistence.runtime.db.DbRead
import dev.viaduct.persistence.runtime.db.DbRoot
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import viaduct.api.grts.ExternalGroupAccessCollection
import viaduct.api.grts.Group
import viaduct.api.grts.GroupMemberCollection
import viaduct.api.resolver.Resolver

@Resolver(objectValueFragment = "fragment _ on Group { id }")
class GroupMembersConnectionResolver(private val dbClient: DbClient) : GroupResolvers.Members() {
    override suspend fun resolve(ctx: Context): GroupMemberCollection =
        dbClient.fetchConnection(
            ctx = ctx,
            dbRead = groupRead(requireNotNull(ctx.getObjectValue().getId()).internalID),
            selections = ctx.selections(),
            field = Group.Fields.members,
        )
}

@Resolver(objectValueFragment = "fragment _ on Group { id }")
class GroupExternalAccessesConnectionResolver(private val dbClient: DbClient) : GroupResolvers.ExternalAccesses() {
    override suspend fun resolve(ctx: Context): ExternalGroupAccessCollection =
        dbClient.fetchConnection(
            ctx = ctx,
            dbRead = groupRead(requireNotNull(ctx.getObjectValue().getId()).internalID),
            selections = ctx.selections(),
            field = Group.Fields.externalAccesses,
        )
}

private fun groupRead(id: String): DbRead =
    DbRead(
        DbRoot(
            field = "groupCollection",
            arguments = "(filter: {uuidId: {eq: \$id}})",
            variableDefinitions = "\$id: UUID!",
            variables = buildJsonObject { put("id", id) },
            singleViaFilteredCollection = true,
        ),
    )
