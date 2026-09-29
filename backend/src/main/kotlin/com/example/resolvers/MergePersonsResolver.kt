package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.PersonMergeWorkflowRuntime
import kotlinx.coroutines.CancellationException
import viaduct.api.resolver.Resolver
import viaduct.api.grts.VoidPayload

@Resolver
class MergePersonsResolver(
    private val personMergeWorkflow: PersonMergeWorkflowRuntime,
) : MutationResolvers.MergePersons() {
    override suspend fun resolve(ctx: Context): VoidPayload {
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            require(ctx.isAdmin) { "Admin required" }
            val targetId = ctx.arguments.targetPersonId
            val sourceId = ctx.arguments.sourcePersonId
            require(targetId != sourceId) { "Cannot merge a person with themselves" }
            personMergeWorkflow.merge(targetId, sourceId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return VoidPayload.Builder(ctx).userErrors(errors).build()
    }
}
