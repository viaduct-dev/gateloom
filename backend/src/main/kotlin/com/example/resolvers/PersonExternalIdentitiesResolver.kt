@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.subtree.SubtreeClient
import com.example.subtree.fetchExternalIdentitiesForPerson
import viaduct.api.resolver.Resolver
import viaduct.api.grts.ExternalIdentity

@Resolver
class PersonExternalIdentitiesResolver(
    private val subtreeClient: SubtreeClient,
) : QueryResolvers.PersonExternalIdentities() {
    override suspend fun resolve(ctx: Context): List<ExternalIdentity> {
        require(ctx.isAdmin) { "Admin required" }
        return subtreeClient.fetchExternalIdentitiesForPerson(
            ctx,
            ctx.arguments.personId.internalID,
            ctx.ownedSelections(),
        )
    }
}
