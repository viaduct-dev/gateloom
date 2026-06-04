package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.grts.ImportRequest
import viaduct.api.resolver.Resolver

@Resolver
class RejectImportRequestResolver(
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.RejectImportRequest() {
    override suspend fun resolve(ctx: Context): ImportRequest {
        val id = ctx.arguments.id.internalID
        val note = ctx.arguments.note

        val req = ctx.authenticatedClient.getPendingImportRequests("github")
            .firstOrNull { it.id == id }
            ?: error("Import request not found or not PENDING: $id")

        ctx.requireTenantPermission(authService, req.tenant_name, TenantPermission.EDITOR)

        val updated = ctx.authenticatedClient.updateImportRequest(
            id = id,
            status = "REJECTED",
            reviewedBy = ctx.userId,
            reviewerNote = note,
        ) ?: error("CAS conflict: import request was already reviewed")

        return updated.toGrt(ctx)
    }
}
