package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.GroupService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.Group
import viaduct.api.grts.GroupStatus

@Resolver
class UpdateGroupResolver(
    private val groupService: GroupService,
) : MutationResolvers.UpdateGroup() {
    override suspend fun resolve(ctx: Context): Group {
        require(ctx.isAdmin) { "Admin required" }
        val input = ctx.arguments.input
        val groupId = input.groupId.internalID
        val name = input.name.trim()
        require(name.isNotEmpty()) { "Group name cannot be empty" }

        val existing = groupService.getGroupById(ctx.authenticatedClient, groupId)
            ?: error("Group not found: $groupId")
        require(existing.name != "Admins") { "Cannot rename the Admins group" }

        val updated = ctx.authenticatedClient.updateGroup(groupId, name, input.description)
        return Group.Builder(ctx)
            .id(ctx.globalIDFor(Group.Reflection, updated.id))
            .name(updated.name)
            .description(updated.description)
            .createdBy(updated.created_by)
            .status(GroupStatus.valueOf(updated.status))
            .members(emptyList())
            .accessSummary(emptyList())
            .createdAt(updated.created_at)
            .updatedAt(updated.updated_at)
            .build()
    }
}
