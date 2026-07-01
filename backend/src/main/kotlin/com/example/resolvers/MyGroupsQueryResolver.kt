package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GroupCollection

@Resolver
class MyGroupsQueryResolver : QueryResolvers.MyGroups() {
    override suspend fun resolve(ctx: Context): GroupCollection {
        val plan = ctx.selections().groupFetchPlan()
        val person = ctx.currentPerson() ?: return emptyList<com.example.services.CheckboxGroupEntity>().toGroupCollection(ctx, plan)
        val memberships = ctx.authenticatedClient.getGroupMembershipsForPerson(person.id)
        if (memberships.isEmpty()) return emptyList<com.example.services.CheckboxGroupEntity>().toGroupCollection(ctx, plan)

        val groupIds = memberships.map { it.group_id }
        return ctx.authenticatedClient.getGroups().filter { it.id in groupIds }.toGroupCollection(ctx, plan)
    }
}
