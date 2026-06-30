package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.UserService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.DeleteUserPayload

@Resolver
class DeleteUserResolver(
    private val userService: UserService
) : MutationResolvers.DeleteUser() {
    override suspend fun resolve(ctx: Context): DeleteUserPayload {
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            val input = ctx.arguments.input
            userService.deleteUser(ctx.authenticatedClient, input.userId)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return DeleteUserPayload.Builder(ctx).userErrors(errors).build()
    }
}
