package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ImportRequestService
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.grts.ImportRequest
import viaduct.api.resolver.Resolver

@Resolver
class SubmitImportRequestResolver(
    private val authService: ViaAccessAuthorizationService,
    private val importRequestService: ImportRequestService,
) : MutationResolvers.SubmitImportRequest() {
    override suspend fun resolve(ctx: Context): ImportRequest {
        val input = ctx.arguments.input
        ctx.requireTenantPermission(authService, input.tenantName, TenantPermission.EDITOR)
        return importRequestService.submit(
            client = ctx.authenticatedClient,
            tenantName = input.tenantName,
            teamSlug = input.teamSlug,
            teamName = input.teamName,
            org = input.org,
            groupName = input.groupName,
            requestedBy = ctx.userId,
        ).toGrt(ctx)
    }
}
