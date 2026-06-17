package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ImportRequestService
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.grts.ImportRequest
import viaduct.api.resolver.Resolver

@Resolver
class ApproveImportRequestResolver(
    private val authService: ViaAccessAuthorizationService,
    private val importRequestService: ImportRequestService,
) : MutationResolvers.ApproveImportRequest() {
    override suspend fun resolve(ctx: Context): ImportRequest {
        val id = ctx.arguments.id.internalID
        val req = ctx.authenticatedClient.getPendingImportRequests("github")
            .firstOrNull { it.id == id }
            ?: error("Import request not found or not PENDING: $id")
        ctx.requireTenantPermission(authService, req.tenant_name, TenantPermission.EDITOR)
        return importRequestService.approve(ctx.authenticatedClient, id, ctx.userId, ctx.arguments.note).toGrt(ctx)
    }
}
