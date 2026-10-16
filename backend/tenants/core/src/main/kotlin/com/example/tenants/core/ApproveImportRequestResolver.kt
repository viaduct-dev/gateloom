package com.example.tenants.core

import com.example.resolvers.*

import com.example.buildUserError
import com.example.tenants.core.resolverbases.MutationResolvers
import com.example.services.ImportRequestService
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.db.importRequestRef
import viaduct.api.resolver.Resolver
import viaduct.api.grts.ImportRequestPayload

@Resolver
class ApproveImportRequestResolver(
    private val authService: ViaAccessAuthorizationService,
    private val importRequestService: ImportRequestService,
) : MutationResolvers.ApproveImportRequest() {
    override suspend fun resolve(ctx: Context): ImportRequestPayload {
        var importRequest: viaduct.api.grts.ImportRequest? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            val id = ctx.arguments.id.internalID
            val req = ctx.authenticatedClient.getPendingImportRequests("github")
                .firstOrNull { it.id == id }
                ?: error("Import request not found or not PENDING: $id")
            ctx.requireTenantPermission(authService, req.tenant_name, TenantPermission.EDITOR)
            val entity =
                importRequestService.approve(
                    ctx.authenticatedClient,
                    id,
                    ctx.userId,
                    ctx.arguments.note,
                )
            importRequest = ctx.importRequestRef(entity.id)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return ImportRequestPayload.Builder(ctx).userErrors(errors).importRequest(importRequest).build()
    }
}
