package com.example.tenants.core

import com.example.resolvers.*

import com.example.buildUserError
import com.example.tenants.core.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.VoidPayload

@Resolver
class SetAssetRequestableResolver(
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.SetAssetRequestable() {
    override suspend fun resolve(ctx: Context): VoidPayload {
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            val assetId = ctx.arguments.assetId.internalID
            val requestable = ctx.arguments.requestable

            val group = ctx.authenticatedClient.getExternalGroupById(assetId)
                ?: error("External group not found: $assetId")

            ctx.requireTenantPermission(authService, group.tenant_name, TenantPermission.EDITOR)
            if (requestable && availablePermissionsFor(group.group_type).isEmpty()) {
                error("Self-service requests are not supported for ${group.group_type}")
            }
            ctx.authenticatedClient.setExternalGroupRequestable(assetId, requestable)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return VoidPayload.Builder(ctx).userErrors(errors).build()
    }
}
