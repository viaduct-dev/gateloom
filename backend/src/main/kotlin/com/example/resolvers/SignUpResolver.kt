package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.AuthService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.AuthSessionPayload
import viaduct.api.grts.AuthUser

/**
 * Resolver for the signUp mutation.
 * Creates a new user account with email and password.
 * This is a public endpoint - no authentication required.
 */
@Resolver
class SignUpResolver(
    private val authService: AuthService
) : MutationResolvers.SignUp() {
    override suspend fun resolve(ctx: Context): AuthSessionPayload {
        var session: viaduct.api.grts.AuthSession? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            val input = ctx.arguments.input
            val response = authService.signUp(input.email, input.password)

            val user = AuthUser.Builder(ctx)
                .id(response.user.id)
                .email(response.user.email ?: "")
                .build()

            session = viaduct.api.grts.AuthSession.Builder(ctx)
                .accessToken(response.accessToken)
                .refreshToken(response.refreshToken)
                .expiresIn(response.expiresIn)
                .user(user)
                .build()
            return AuthSessionPayload.Builder(ctx).userErrors(errors).session(session).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
            return AuthSessionPayload.Builder(ctx).userErrors(errors).build()
        }
    }
}
