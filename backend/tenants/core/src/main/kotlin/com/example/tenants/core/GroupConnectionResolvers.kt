@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.tenants.core

import com.example.tenants.core.resolverbases.GroupResolvers
import dev.viaduct.persistence.runtime.db.DbClient
import dev.viaduct.persistence.runtime.db.DbLookup
import viaduct.api.grts.ExternalGroupAccessCollection
import viaduct.api.grts.Group
import viaduct.api.grts.GroupMemberCollection
import viaduct.api.resolver.Resolver

@Resolver(objectValueFragment = "fragment _ on Group { id }")
class GroupMembersConnectionResolver(
    private val dbClient: DbClient,
) : GroupResolvers.Members() {
    private val members = DbLookup.related(Group.Fields.members)

    override suspend fun resolve(ctx: Context): GroupMemberCollection =
        dbClient.lookupConnection(ctx, members, ctx.getObjectValue().getIdOrThrow())
}

@Resolver(objectValueFragment = "fragment _ on Group { id }")
class GroupExternalAccessesConnectionResolver(
    private val dbClient: DbClient,
) : GroupResolvers.ExternalAccesses() {
    private val accesses = DbLookup.related(Group.Fields.externalAccesses)

    override suspend fun resolve(ctx: Context): ExternalGroupAccessCollection =
        dbClient.lookupConnection(ctx, accesses, ctx.getObjectValue().getIdOrThrow())
}
