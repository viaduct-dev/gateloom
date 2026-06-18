package com.example.resolvers

import com.example.resolvers.resolverbases.DiscordServerResolvers
import com.example.services.DiscordRolePolicyEntity
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.DiscordRolePolicy
import viaduct.api.grts.PolicySyncStatus

@Resolver(objectValueFragment = "fragment _ on DiscordServer { id }")
class DiscordRolePoliciesResolver(
    private val viaAccessService: ViaAccessService,
) : DiscordServerResolvers.RolePolicies() {
    override suspend fun resolve(ctx: Context): List<DiscordRolePolicy> {
        val externalGroupId = ctx.getObjectValue().getId().internalID
        return viaAccessService.getDiscordRolePoliciesByServer(ctx.authenticatedClient, externalGroupId)
            .map { it.toGrt(ctx) }
    }
}

internal fun DiscordRolePolicyEntity.toGrt(ctx: viaduct.api.context.ExecutionContext): DiscordRolePolicy =
    DiscordRolePolicy.Builder(ctx)
        .id(ctx.globalIDFor(DiscordRolePolicy.Reflection, id))
        .groupId(group_id)
        .externalGroupId(external_group_id)
        .roleId(role_id)
        .roleName(role_name)
        .syncStatus(PolicySyncStatus.valueOf(sync_status))
        .build()
