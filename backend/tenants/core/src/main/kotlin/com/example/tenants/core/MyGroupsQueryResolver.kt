package com.example.tenants.core

import com.example.resolvers.*

import com.example.tenants.core.resolverbases.QueryResolvers
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GroupCollection
import viaduct.api.grts.Query
import viaduct.apiannotations.ExperimentalApi

@Resolver
class MyGroupsQueryResolver : QueryResolvers.MyGroups() {
    @OptIn(ExperimentalApi::class)
    override suspend fun resolve(ctx: Context): GroupCollection {
        return ctx.ref(Query.groups {
            first(ctx.arguments.first)
            after(ctx.arguments.after)
            last(ctx.arguments.last)
            before(ctx.arguments.before)
        })
    }
}
