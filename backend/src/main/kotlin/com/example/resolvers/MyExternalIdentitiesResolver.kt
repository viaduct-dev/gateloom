@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.subtree.SubtreeClient
import com.example.subtree.fetchExternalIdentitiesForPerson
import viaduct.api.resolver.Resolver
import viaduct.api.grts.ExternalIdentity

@Resolver
class MyExternalIdentitiesResolver(
    private val subtreeClient: SubtreeClient,
) : QueryResolvers.MyExternalIdentities() {
    override suspend fun resolve(ctx: Context): List<ExternalIdentity> {
        val person = ctx.currentPerson() ?: return emptyList()
        return subtreeClient.fetchExternalIdentitiesForPerson(ctx, person.id, ctx.ownedSelections())
    }
}
