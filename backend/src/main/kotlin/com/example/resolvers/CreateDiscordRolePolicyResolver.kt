package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ViaAccessService
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.sync.DiscordClient
import viaduct.api.resolver.Resolver
import viaduct.api.grts.DiscordRolePolicy

@Resolver
class CreateDiscordRolePolicyResolver(
    private val viaAccessService: ViaAccessService,
    private val authService: ViaAccessAuthorizationService,
    private val discordClient: DiscordClient?,
) : MutationResolvers.CreateDiscordRolePolicy() {
    override suspend fun resolve(ctx: Context): DiscordRolePolicy {
        ctx.requireTenantPermission(authService, "discord", TenantPermission.EDITOR)

        val input = ctx.arguments.input
        val externalGroupId = input.externalGroupId.internalID
        val groupId = input.groupId.internalID
        val roleId = input.roleId

        // Resolve the role name from Discord so we can store it for display
        val roleName = resolveRoleName(ctx, externalGroupId, roleId)

        val policy = viaAccessService.createDiscordRolePolicy(
            ctx.authenticatedClient, externalGroupId, groupId, roleId, roleName
        )

        // Enqueue a reconcile so the role gets assigned on the next sync cycle
        enqueueReconcile(ctx.authenticatedClient, externalGroupId)

        return policy.toGrt(ctx)
    }

    private suspend fun resolveRoleName(ctx: viaduct.api.context.ExecutionContext, externalGroupId: String, roleId: String): String {
        val client = discordClient ?: return roleId
        val (_, discordGroup) = viaAccessService.getDiscordOrgGroups(ctx.authenticatedClient)
            .firstOrNull { (group, _) -> group.id == externalGroupId } ?: return roleId
        return client.listRoles(discordGroup.guild_id)
            .firstOrNull { it.id == roleId }?.name ?: roleId
    }
}
