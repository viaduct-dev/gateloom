package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.GroupService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.UpdateGroupPayload
import viaduct.api.grts.GroupStatus

@Resolver
class UpdateGroupResolver(
    private val groupService: GroupService,
) : MutationResolvers.UpdateGroup() {
    override suspend fun resolve(ctx: Context): UpdateGroupPayload {
        var group: viaduct.api.grts.Group? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            require(ctx.isAdmin) { "Admin required" }
            val input = ctx.arguments.input
            val groupId = input.groupId.internalID
            val name = input.name.trim()
            require(name.isNotEmpty()) { "Group name cannot be empty" }

            val existing = groupService.getGroupById(ctx.authenticatedClient, groupId)
                ?: error("Group not found: $groupId")
            require(existing.name != "Admins") { "Cannot rename the Admins group" }

            val updated = ctx.authenticatedClient.updateGroup(groupId, name, input.description)
            group = viaduct.api.grts.Group.Builder(ctx)
                .id(ctx.globalIDFor(viaduct.api.grts.Group.Reflection, updated.id))
                .name(updated.name)
                .description(updated.description)
                .createdBy(updated.created_by)
                .status(GroupStatus.valueOf(updated.status))
                .members(emptyList())
                .accessSummary(emptyList())
                .createdAt(updated.created_at)
                .updatedAt(updated.updated_at)
                .build()
            return UpdateGroupPayload.Builder(ctx).userErrors(errors).group(group).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
            return UpdateGroupPayload.Builder(ctx).userErrors(errors).build()
        }
    }
}
