package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.UserService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.SetUserAdminPayload

@Resolver
class SetUserAdminResolver(
    private val userService: UserService
) : MutationResolvers.SetUserAdmin() {
    override suspend fun resolve(ctx: Context): SetUserAdminPayload {
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            val input = ctx.arguments.input
            userService.setUserAdmin(ctx.authenticatedClient, input.userId, input.isAdmin)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return SetUserAdminPayload.Builder(ctx).userErrors(errors).build()
    }
}
