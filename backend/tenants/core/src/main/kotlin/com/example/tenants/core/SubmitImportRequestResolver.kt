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
class SubmitImportRequestResolver(
    private val authService: ViaAccessAuthorizationService,
    private val importRequestService: ImportRequestService,
) : MutationResolvers.SubmitImportRequest() {
    override suspend fun resolve(ctx: Context): ImportRequestPayload {
        var importRequest: viaduct.api.grts.ImportRequest? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            val input = ctx.arguments.input
            ctx.requireTenantPermission(authService, input.tenantName, TenantPermission.EDITOR)
            val entity = importRequestService.submit(
                client = ctx.authenticatedClient,
                tenantName = input.tenantName,
                teamSlug = input.teamSlug,
                teamName = input.teamName,
                org = input.org,
                groupName = input.groupName,
                requestedBy = ctx.userId,
            )
            importRequest = ctx.importRequestRef(entity.id)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return ImportRequestPayload.Builder(ctx).userErrors(errors).importRequest(importRequest).build()
    }
}
