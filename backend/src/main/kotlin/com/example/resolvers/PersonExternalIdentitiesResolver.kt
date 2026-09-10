@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.db.externalIdentityRef
import dev.viaduct.persistence.runtime.db.DbClient
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import viaduct.api.resolver.Resolver
import viaduct.api.grts.ExternalIdentity

@Resolver
class PersonExternalIdentitiesResolver(
    private val dbClient: DbClient,
) : QueryResolvers.PersonExternalIdentities() {
    override suspend fun resolve(ctx: Context): List<ExternalIdentity> {
        require(ctx.isAdmin) { "Admin required" }
        return dbClient.fetchUuidIds(
            ctx = ctx,
            collectionField = "externalIdentityCollection",
            arguments = "(filter: {personId: {eq: \$personId}})",
            variableDefinitions = "\$personId: UUID!",
            variables = buildJsonObject { put("personId", ctx.arguments.personId.internalID) },
        ).map(ctx::externalIdentityRef)
    }
}
