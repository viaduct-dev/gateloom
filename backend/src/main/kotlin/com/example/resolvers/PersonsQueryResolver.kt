@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.subtree.personRef
import dev.viaduct.persistence.runtime.SubtreeClient
import viaduct.api.resolver.Resolver
import viaduct.api.grts.Person

@Resolver
class PersonsQueryResolver(
    private val subtreeClient: SubtreeClient,
) : QueryResolvers.Persons() {
    override suspend fun resolve(ctx: Context): List<Person> {
        require(ctx.isAdmin) { "Admin required" }
        return subtreeClient.fetchUuidIds(ctx, "personCollection").map(ctx::personRef)
    }
}
