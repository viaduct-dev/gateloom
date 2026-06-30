package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.MergePersonsPayload

@Resolver
class MergePersonsResolver(
    private val viaAccessService: ViaAccessService) : MutationResolvers.MergePersons() {
    override suspend fun resolve(ctx: Context): MergePersonsPayload {
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            require(ctx.isAdmin) { "Admin required" }
            val targetId = ctx.arguments.targetPersonId
            val sourceId = ctx.arguments.sourcePersonId
            require(targetId != sourceId) { "Cannot merge a person with themselves" }
            viaAccessService.mergePersons(ctx.authenticatedClient, targetId, sourceId)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return MergePersonsPayload.Builder(ctx).userErrors(errors).build()
    }
}
