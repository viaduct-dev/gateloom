package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.GroupService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.ArchiveGroupPayload
import viaduct.api.grts.GroupStatus

@Resolver
class ArchiveGroupResolver(
    private val groupService: GroupService) : MutationResolvers.ArchiveGroup() {
    override suspend fun resolve(ctx: Context): ArchiveGroupPayload {
        var group: viaduct.api.grts.Group? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            require(ctx.isAdmin) { "Admin required" }

            val groupId = ctx.arguments.input.groupId.internalID
            val affectedAssets = ctx.authenticatedClient.getExternalGroupsAffectedByGroup(groupId)

            val finalStatus: GroupStatus
            if (affectedAssets.isEmpty()) {
                // No external memberships to clean up — go straight to ARCHIVED.
                groupService.updateGroupStatus(ctx.authenticatedClient, groupId, "ARCHIVED")
                finalStatus = GroupStatus.ARCHIVED
            } else {
                // Enqueue reconcile jobs; the sync worker advances to ARCHIVED once all complete.
                groupService.updateGroupStatus(ctx.authenticatedClient, groupId, "DELETING")
                for (asset in affectedAssets) {
                    ctx.authenticatedClient.createSyncJob(asset.assetId, asset.assetType, asset.tenantName, "RECONCILE_ASSET")
                }
                finalStatus = GroupStatus.DELETING
            }

            val groupEntity = groupService.getGroupById(ctx.authenticatedClient, groupId)
                ?: error("Group $groupId not found after status update")

            group = viaduct.api.grts.Group.Builder(ctx)
                .id(ctx.globalIDFor(viaduct.api.grts.Group.Reflection, groupEntity.id))
                .name(groupEntity.name)
                .description(groupEntity.description)
                .createdBy(groupEntity.created_by)
                .status(finalStatus)
                .createdAt(groupEntity.created_at)
                .updatedAt(groupEntity.updated_at)
                .build()
            return ArchiveGroupPayload.Builder(ctx).userErrors(errors).group(group).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
            return ArchiveGroupPayload.Builder(ctx).userErrors(errors).build()
        }
    }
}
