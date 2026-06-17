package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.AccessRequestService
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.AccessRequest

@Resolver
class CancelAccessRequestResolver(
    private val authService: ViaAccessAuthorizationService,
    private val accessRequestService: AccessRequestService,
) : MutationResolvers.CancelAccessRequest() {
    override suspend fun resolve(ctx: Context): AccessRequest {
        val requestId = ctx.arguments.id.internalID
        val request = ctx.authenticatedClient.getAccessRequestById(requestId)
            ?: error("Access request not found: $requestId")

        // Cancellation is allowed by the requester themselves or a tenant EDITOR/OWNER
        if (request.requested_by != ctx.userId) {
            ctx.requireTenantPermission(authService, request.tenant_name, TenantPermission.EDITOR)
        }

        return accessRequestService.cancel(ctx.authenticatedClient, requestId, ctx.userId).toGrt(ctx)
    }
}
