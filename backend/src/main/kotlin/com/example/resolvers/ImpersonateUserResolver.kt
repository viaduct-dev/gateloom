package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.ImpersonateUserPayload

@Resolver
class ImpersonateUserResolver(
    private val viaAccessService: ViaAccessService,
    private val supabaseService: SupabaseService,
) : MutationResolvers.ImpersonateUser() {
    override suspend fun resolve(ctx: Context): ImpersonateUserPayload {
        var impersonationToken: viaduct.api.grts.ImpersonationToken? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            val requestContext = ctx.requestContext as? com.example.config.RequestContext
                ?: error("No request context")
            if (!requestContext.graphQLContext.isAdmin) {
                error("Admin required")
            }

            val personId = ctx.arguments.personId.internalID
            val person = ctx.authenticatedClient.getPersonById(personId)
                ?: error("Person $personId not found")
            val authUserId = person.auth_user_id
                ?: error("Person $personId has no auth account — cannot impersonate")

            val serviceRoleKey = System.getenv("SUPABASE_SERVICE_ROLE_KEY")
                ?: error("SUPABASE_SERVICE_ROLE_KEY not configured")
            val anonKey = System.getenv("SUPABASE_ANON_KEY")
                ?: error("SUPABASE_ANON_KEY not configured")

            val (accessToken, email) = ctx.authenticatedClient.generateImpersonationToken(
                authUserId, serviceRoleKey, anonKey
            )

            impersonationToken = viaduct.api.grts.ImpersonationToken.Builder(ctx)
                .accessToken(accessToken)
                .userId(authUserId)
                .email(email)
                .build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return ImpersonateUserPayload.Builder(ctx).userErrors(errors).impersonationToken(impersonationToken).build()
    }
}
