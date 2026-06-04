package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver

@Resolver
class MergePersonsResolver(
    private val viaAccessService: ViaAccessService) : MutationResolvers.MergePersons() {
    override suspend fun resolve(ctx: Context): Boolean {
        require(ctx.isAdmin) { "Admin required" }
        val targetId = ctx.arguments.targetPersonId
        val sourceId = ctx.arguments.sourcePersonId
        require(targetId != sourceId) { "Cannot merge a person with themselves" }
        return viaAccessService.mergePersons(ctx.authenticatedClient, targetId, sourceId)
    }
}
