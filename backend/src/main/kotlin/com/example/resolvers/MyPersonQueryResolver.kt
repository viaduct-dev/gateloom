@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.subtree.personRef
import viaduct.api.resolver.Resolver
import viaduct.api.grts.Person

@Resolver
class MyPersonQueryResolver : QueryResolvers.MyPerson() {
    override suspend fun resolve(ctx: Context): Person? {
        val person = ctx.currentPerson() ?: return null
        return ctx.personRef(person.id)
    }
}
