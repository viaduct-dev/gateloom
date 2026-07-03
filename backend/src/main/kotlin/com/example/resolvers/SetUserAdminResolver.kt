package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.UserService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.VoidPayload

@Resolver
class SetUserAdminResolver(
    private val userService: UserService
) : MutationResolvers.SetUserAdmin() {
    override suspend fun resolve(ctx: Context): VoidPayload {
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            val input = ctx.arguments.input
            userService.setUserAdmin(ctx.authenticatedClient, input.userId, input.isAdmin)
            return VoidPayload.Builder(ctx).userErrors(errors).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
            return VoidPayload.Builder(ctx).userErrors(errors).build()
        }
    }
}
