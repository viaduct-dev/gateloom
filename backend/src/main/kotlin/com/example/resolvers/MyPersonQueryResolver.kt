@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.subtree.SubtreeClient
import com.example.subtree.fetchPerson
import viaduct.api.resolver.Resolver
import viaduct.api.grts.Person

@Resolver
class MyPersonQueryResolver(
    private val subtreeClient: SubtreeClient,
) : QueryResolvers.MyPerson() {
    override suspend fun resolve(ctx: Context): Person? {
        val person = ctx.currentPerson() ?: return null
        return subtreeClient.fetchPerson(ctx, person.id, ctx.ownedSelections())
    }
}
