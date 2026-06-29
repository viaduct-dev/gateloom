package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.AccessRequestService
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.AccessRequest

@Resolver
class RejectAccessRequestResolver(
    private val authService: ViaAccessAuthorizationService,
    private val accessRequestService: AccessRequestService,
) : MutationResolvers.RejectAccessRequest() {
    override suspend fun resolve(ctx: Context): AccessRequest {
        val requestId = ctx.arguments.id.internalID
        val request = ctx.authenticatedClient.getAccessRequestById(requestId)
            ?: error("Access request not found: $requestId")
        ctx.requireTenantPermission(authService, request.tenant_name, TenantPermission.EDITOR)
        return accessRequestService.reject(ctx.authenticatedClient, requestId, ctx.userId, ctx.arguments.note).toGrt(ctx)
    }
}
