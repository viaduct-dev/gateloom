package com.example.tenants.core

import com.example.resolvers.*

import com.example.buildUserError
import com.example.tenants.core.resolverbases.MutationResolvers
import com.example.services.GroupService
import com.example.services.ViaAccessService
import com.example.db.groupRef
import com.example.db.syncJobRef
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GrantGroupAccessPayload
import viaduct.api.grts.SyncJob

@Resolver
class GrantGroupAccessResolver(
    private val viaAccessService: ViaAccessService,
    private val groupService: GroupService,
) : MutationResolvers.GrantGroupAccess() {
    override suspend fun resolve(ctx: Context): GrantGroupAccessPayload {
        var groupAccessResult: viaduct.api.grts.GroupAccessResult? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            val groupId = ctx.arguments.groupId.internalID
            val client = ctx.authenticatedClient

            val syncJobs = mutableListOf<SyncJob>()

            for (grant in ctx.arguments.grants) {
                val assetId = grant.assetId.internalID
                val permission = grant.permission

                val externalGroup = client.getExternalGroupById(assetId)
                    ?: error("External group not found: $assetId")

                val jobEntity = when (externalGroup.group_type) {
                    "GITHUB_TEAM" -> {
                        viaAccessService.createGitHubTeamMembership(client, assetId, groupId, permission)
                        client.createSyncJob(assetId, externalGroup.group_type, externalGroup.tenant_name, "RECONCILE_ASSET")
                    }
                    "ASANA_PROJECT" -> {
                        viaAccessService.createAsanaProjectMembership(client, assetId, groupId, permission)
                        client.createSyncJob(assetId, externalGroup.group_type, externalGroup.tenant_name, "RECONCILE_ASSET")
                    }
                    else -> error("Unsupported group type: ${externalGroup.group_type}")
                }
                syncJobs.add(ctx.syncJobRef(jobEntity.id))
            }

            groupService.getGroupById(client, groupId) ?: error("Group not found: $groupId")

            groupAccessResult = viaduct.api.grts.GroupAccessResult.Builder(ctx)
                .group(ctx.groupRef(groupId))
                .syncJobs(syncJobs)
                .build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return GrantGroupAccessPayload.Builder(ctx).userErrors(errors).groupAccessResult(groupAccessResult).build()
    }
}
