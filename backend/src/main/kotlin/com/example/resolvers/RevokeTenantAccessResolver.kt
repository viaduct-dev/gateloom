package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.VoidPayload

@Resolver
class RevokeTenantAccessResolver(
    private val viaAccessService: ViaAccessService,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.RevokeTenantAccess() {
    override suspend fun resolve(ctx: Context): VoidPayload {
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            val policyId = ctx.arguments.input.tenantAssetPolicyId.internalID

            // Resolve the policy -> tenant asset -> tenant name, then enforce OWNER permission
            val policy = ctx.authenticatedClient.getTenantAssetPolicyById(policyId)
                ?: throw IllegalArgumentException("Tenant asset policy not found: $policyId")
            val tenantAsset = viaAccessService.getTenantAssetById(ctx.authenticatedClient, policy.tenant_asset_id)
                ?: throw IllegalArgumentException("Tenant asset not found: ${policy.tenant_asset_id}")
            ctx.requireTenantPermission(authService, tenantAsset.tenant_name, com.example.services.TenantPermission.OWNER)

            viaAccessService.deleteTenantAssetPolicy(ctx.authenticatedClient, policyId)
            return VoidPayload.Builder(ctx).userErrors(errors).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
            return VoidPayload.Builder(ctx).userErrors(errors).build()
        }
    }
}
