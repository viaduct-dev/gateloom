package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GroupCollection
import viaduct.api.grts.Query
import viaduct.api.grts.Query_Groups_Arguments
import viaduct.apiannotations.ExperimentalApi

@Resolver
class MyGroupsQueryResolver : QueryResolvers.MyGroups() {
    @OptIn(ExperimentalApi::class)
    override suspend fun resolve(ctx: Context): GroupCollection {
        val arguments = Query_Groups_Arguments.Builder(ctx)
            .first(ctx.arguments.first)
            .after(ctx.arguments.after)
            .last(ctx.arguments.last)
            .before(ctx.arguments.before)
            .build()
        return ctx.rootFieldRef(Query.Fields.groups, arguments)
    }
}
