package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.UserService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.VoidPayload

@Resolver
class DeleteUserResolver(
    private val userService: UserService
) : MutationResolvers.DeleteUser() {
    override suspend fun resolve(ctx: Context): VoidPayload {
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            val input = ctx.arguments.input
            userService.deleteUser(ctx.authenticatedClient, input.userId)
            return VoidPayload.Builder(ctx).userErrors(errors).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
            return VoidPayload.Builder(ctx).userErrors(errors).build()
        }
    }
}
