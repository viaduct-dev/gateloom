package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.grts.ImportRequest
import viaduct.api.resolver.Resolver

@Resolver
class SubmitImportRequestResolver(
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.SubmitImportRequest() {
    override suspend fun resolve(ctx: Context): ImportRequest {
        val input = ctx.arguments.input
        ctx.requireTenantPermission(authService, input.tenantName, TenantPermission.EDITOR)
        val entity = ctx.authenticatedClient.createImportRequest(
            tenantName = input.tenantName,
            teamSlug = input.teamSlug,
            teamName = input.teamName,
            org = input.org,
            groupName = input.groupName,
            requestedBy = ctx.userId,
        )
        return entity.toGrt(ctx)
    }
}
