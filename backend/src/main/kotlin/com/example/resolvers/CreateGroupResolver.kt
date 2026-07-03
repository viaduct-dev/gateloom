package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.GroupService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.CreateGroupPayload

@Resolver
class CreateGroupResolver(
    private val groupService: GroupService) : MutationResolvers.CreateGroup() {
    override suspend fun resolve(ctx: Context): CreateGroupPayload {
        var group: viaduct.api.grts.Group? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            require(ctx.isAdmin) { "Admin required" }
            val input = ctx.arguments.input
            val userId = ctx.userId

            val groupEntity = groupService.createGroup(
                authenticatedClient = ctx.authenticatedClient,
                name = input.name,
                description = input.description,
                createdBy = userId
            )

            group = viaduct.api.grts.Group.Builder(ctx)
                .id(ctx.globalIDFor(viaduct.api.grts.Group.Reflection, groupEntity.id))
                .name(groupEntity.name)
                .description(groupEntity.description)
                .createdBy(groupEntity.created_by)
                .status(viaduct.api.grts.GroupStatus.ACTIVE)
                .createdAt(groupEntity.created_at)
                .updatedAt(groupEntity.updated_at)
                .build()
            return CreateGroupPayload.Builder(ctx).userErrors(errors).group(group).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
            return CreateGroupPayload.Builder(ctx).userErrors(errors).build()
        }
    }
}
