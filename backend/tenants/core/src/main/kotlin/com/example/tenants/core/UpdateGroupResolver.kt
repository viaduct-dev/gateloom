package com.example.tenants.core

import com.example.resolvers.*

import com.example.buildUserError
import com.example.tenants.core.resolverbases.MutationResolvers
import com.example.services.GroupService
import com.example.db.groupRef
import viaduct.api.resolver.Resolver
import viaduct.api.grts.UpdateGroupPayload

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

            ctx.authenticatedClient.updateGroup(groupId, name, input.description)
            group = ctx.groupRef(groupId)
            return UpdateGroupPayload.Builder(ctx).userErrors(errors).group(group).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return UpdateGroupPayload.Builder(ctx).userErrors(errors).group(group).build()
    }
}
