package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ViaAccessService
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver

@Resolver
class DeleteDiscordRolePolicyResolver(
    private val viaAccessService: ViaAccessService,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.DeleteDiscordRolePolicy() {
    override suspend fun resolve(ctx: Context): Boolean {
        ctx.requireTenantPermission(authService, "discord", TenantPermission.EDITOR)

        val policyId = ctx.arguments.input.policyId.internalID
        val policy = viaAccessService.getDiscordRolePolicyById(ctx.authenticatedClient, policyId)
            ?: return false

        val result = viaAccessService.deleteDiscordRolePolicy(ctx.authenticatedClient, policyId)

        // Enqueue a reconcile so the role gets removed on the next sync cycle
        enqueueReconcile(ctx.authenticatedClient, policy.external_group_id)

        return result
    }
}
