@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.subtree.SubtreeClient
import com.example.subtree.fetchPersons
import viaduct.api.resolver.Resolver
import viaduct.api.grts.Person

@Resolver
class PersonsQueryResolver(
    private val subtreeClient: SubtreeClient,
) : QueryResolvers.Persons() {
    override suspend fun resolve(ctx: Context): List<Person> {
        require(ctx.isAdmin) { "Admin required" }
        return subtreeClient.fetchPersons(ctx, ctx.ownedSelections())
    }
}
