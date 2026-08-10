package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GroupCollection
import viaduct.api.grts.Query
import viaduct.api.types.Arguments
import viaduct.apiannotations.ExperimentalApi

@Resolver
class MyGroupsQueryResolver : QueryResolvers.MyGroups() {
    @OptIn(ExperimentalApi::class)
    override suspend fun resolve(ctx: Context): GroupCollection {
        return ctx.rootFieldRef(Query.Fields.groups, Arguments.NoArguments)
    }
}
