package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver

@Resolver
class DeleteDiscordServerMembershipResolver(
    private val viaAccessService: ViaAccessService,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.DeleteDiscordServerMembership() {
    override suspend fun resolve(ctx: Context): Boolean {
        ctx.requireTenantPermission(authService, "discord", TenantPermission.EDITOR)

        val membershipId = ctx.arguments.input.membershipId.internalID

        // Look up external group before deletion so we can enqueue reconcile
        val membership = ctx.authenticatedClient.getDiscordOrgMembershipById(membershipId)
        val result = viaAccessService.deleteDiscordOrgMembership(ctx.authenticatedClient, membershipId)

        if (membership != null) {
            val eg = ctx.authenticatedClient.getExternalGroupById(membership.external_group_id)
            if (eg != null) {
                ctx.authenticatedClient.createSyncJob(eg.id, eg.group_type, eg.tenant_name, "RECONCILE_ASSET")
            }
        }

        return result
    }
}
