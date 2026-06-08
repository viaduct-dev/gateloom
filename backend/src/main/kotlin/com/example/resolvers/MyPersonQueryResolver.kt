package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import viaduct.api.resolver.Resolver
import viaduct.api.grts.Person

@Resolver
class MyPersonQueryResolver : QueryResolvers.MyPerson() {
    override suspend fun resolve(ctx: Context): Person? {
        val person = ctx.currentPerson() ?: return null
        return person.toGrt(ctx)
    }
}
