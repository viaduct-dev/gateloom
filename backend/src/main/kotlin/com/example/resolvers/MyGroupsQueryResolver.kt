package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import viaduct.api.globalid.GlobalID
import viaduct.api.resolver.Resolver
import viaduct.api.grts.Group
import viaduct.api.grts.GroupStatus

@Resolver
class MyGroupsQueryResolver : QueryResolvers.MyGroups() {
    override suspend fun resolve(ctx: Context): List<Group> {
        val person = ctx.currentPerson() ?: return emptyList()
        val memberships = ctx.authenticatedClient.getGroupMembershipsForPerson(person.id)
        if (memberships.isEmpty()) return emptyList()

        val groupIds = memberships.map { it.group_id }
        val groups = ctx.authenticatedClient.getGroups()
            .filter { it.id in groupIds }

        return groups.map { g ->
            Group.Builder(ctx)
                .id(ctx.globalIDFor(Group.Reflection, g.id))
                .name(g.name)
                .description(g.description)
                .createdBy(g.created_by)
                .status(GroupStatus.valueOf(g.status))
                .createdAt(g.created_at)
                .updatedAt(g.updated_at)
                .build()
        }
    }
}
