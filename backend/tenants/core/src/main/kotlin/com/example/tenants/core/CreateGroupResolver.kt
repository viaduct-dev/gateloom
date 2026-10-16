package com.example.tenants.core

import com.example.resolvers.*

import com.example.buildUserError
import com.example.tenants.core.resolverbases.MutationResolvers
import com.example.services.GroupService
import com.example.db.groupRef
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

            group = ctx.groupRef(groupEntity.id)
            return CreateGroupPayload.Builder(ctx).userErrors(errors).group(group).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return CreateGroupPayload.Builder(ctx).userErrors(errors).group(group).build()
    }
}
