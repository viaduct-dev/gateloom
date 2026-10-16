package com.example.tenants.core

import com.example.resolvers.*

import com.example.buildUserError
import com.example.tenants.core.resolverbases.MutationResolvers
import com.example.services.AccessRequestService
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.db.accessRequestRef
import viaduct.api.resolver.Resolver
import viaduct.api.grts.AccessRequestPayload

@Resolver
class CancelAccessRequestResolver(
    private val authService: ViaAccessAuthorizationService,
    private val accessRequestService: AccessRequestService,
) : MutationResolvers.CancelAccessRequest() {
    override suspend fun resolve(ctx: Context): AccessRequestPayload {
        var accessRequest: viaduct.api.grts.AccessRequest? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            val requestId = ctx.arguments.id.internalID
            val request = ctx.authenticatedClient.getAccessRequestById(requestId)
                ?: error("Access request not found: $requestId")

            // Cancellation is allowed by the requester themselves or a tenant EDITOR/OWNER
            if (request.requested_by != ctx.userId) {
                ctx.requireTenantPermission(authService, request.tenant_name, TenantPermission.EDITOR)
            }

            val entity =
                accessRequestService.cancel(ctx.authenticatedClient, requestId, ctx.userId)
            accessRequest = ctx.accessRequestRef(entity.id)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return AccessRequestPayload.Builder(ctx).userErrors(errors).accessRequest(accessRequest).build()
    }
}
