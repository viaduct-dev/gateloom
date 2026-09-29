package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import dev.viaduct.persistence.runtime.db.DbClient
import dev.viaduct.persistence.runtime.db.PgGraphqlDelete
import dev.viaduct.persistence.runtime.db.PgGraphqlFilter
import dev.viaduct.persistence.runtime.db.PgGraphqlObject
import dev.viaduct.persistence.runtime.db.PgGraphqlUpdate
import kotlinx.coroutines.CancellationException
import viaduct.api.grts.ExternalIdentity
import viaduct.api.grts.GroupMember
import viaduct.api.grts.Person
import viaduct.api.resolver.Resolver
import viaduct.api.grts.VoidPayload

@Resolver
class MergePersonsResolver(
    private val dbClient: DbClient,
) : MutationResolvers.MergePersons() {
    override suspend fun resolve(ctx: Context): VoidPayload {
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            require(ctx.isAdmin) { "Admin required" }
            val targetId = ctx.arguments.targetPersonId
            val sourceId = ctx.arguments.sourcePersonId
            require(targetId != sourceId) { "Cannot merge a person with themselves" }
            dbClient.transaction(ctx) {
                entity<GroupMember>().update(
                    PgGraphqlUpdate(
                        values = PgGraphqlObject.of("personId" to targetId),
                        filter = PgGraphqlFilter.eq("personId", sourceId),
                        atMost = MAX_MERGED_RECORDS,
                    ),
                )
                entity<ExternalIdentity>().update(
                    PgGraphqlUpdate(
                        values = PgGraphqlObject.of("personId" to targetId),
                        filter = PgGraphqlFilter.eq("personId", sourceId),
                        atMost = MAX_MERGED_RECORDS,
                    ),
                )
                entity<Person>().delete(
                    PgGraphqlDelete(PgGraphqlFilter.eq("uuidId", sourceId)),
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return VoidPayload.Builder(ctx).userErrors(errors).build()
    }

    private companion object {
        const val MAX_MERGED_RECORDS = 1_000_000
    }
}
