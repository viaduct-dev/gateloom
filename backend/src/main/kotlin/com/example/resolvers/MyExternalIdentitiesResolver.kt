@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.subtree.externalIdentityRef
import dev.viaduct.persistence.runtime.SubtreeClient
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import viaduct.api.resolver.Resolver
import viaduct.api.grts.ExternalIdentity

@Resolver
class MyExternalIdentitiesResolver(
    private val subtreeClient: SubtreeClient,
) : QueryResolvers.MyExternalIdentities() {
    override suspend fun resolve(ctx: Context): List<ExternalIdentity> {
        val person = ctx.currentPerson() ?: return emptyList()
        return subtreeClient.fetchUuidIds(
            ctx = ctx,
            collectionField = "externalIdentityCollection",
            arguments = "(filter: {personId: {eq: \$personId}})",
            variableDefinitions = "\$personId: UUID!",
            variables = buildJsonObject { put("personId", person.id) },
        ).map(ctx::externalIdentityRef)
    }
}
