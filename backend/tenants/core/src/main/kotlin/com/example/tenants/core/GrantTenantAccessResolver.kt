package com.example.tenants.core

import com.example.resolvers.*

import com.example.buildUserError
import com.example.tenants.core.resolverbases.MutationResolvers
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import com.example.db.tenantAssetPolicyRef
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GrantTenantAccessPayload

@Resolver
class GrantTenantAccessResolver(
    private val viaAccessService: ViaAccessService,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.GrantTenantAccess() {
    override suspend fun resolve(ctx: Context): GrantTenantAccessPayload {
        var tenantAssetPolicy: viaduct.api.grts.TenantAssetPolicy? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            val input = ctx.arguments.input
            val tenantAssetId = input.tenantAssetId.internalID
            val groupId = input.groupId.internalID
            val permission = input.permission.name

            // Resolve the tenant asset to get the tenant name, then enforce OWNER permission
            val tenantAsset = viaAccessService.getTenantAssetById(ctx.authenticatedClient, tenantAssetId)
                ?: throw IllegalArgumentException("Tenant asset not found: $tenantAssetId")
            ctx.requireTenantPermission(authService, tenantAsset.tenant_name, com.example.services.TenantPermission.OWNER)

            val entity = viaAccessService.createTenantAssetPolicy(
                ctx.authenticatedClient, tenantAssetId, groupId, permission
            )
            tenantAssetPolicy = ctx.tenantAssetPolicyRef(entity.id)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return GrantTenantAccessPayload.Builder(ctx).userErrors(errors).tenantAssetPolicy(tenantAssetPolicy).build()
    }
}
