package com.example.resolvers

import com.example.AuthenticatedSupabaseClient
import com.example.resolvers.resolverbases.QueryResolvers
import viaduct.api.resolver.Resolver
import viaduct.api.grts.OnboardingRequest

@Resolver
class PendingOnboardingRequestsResolver(
    private val serviceClient: AuthenticatedSupabaseClient?,
) : QueryResolvers.PendingOnboardingRequests() {
    override suspend fun resolve(ctx: Context): List<OnboardingRequest> {
        require(ctx.isAdmin) { "Admin required" }
        val svc = serviceClient ?: error("SUPABASE_SERVICE_ROLE_KEY not configured")
        return svc.getOnboardingRequestsByStatus("PENDING")
            .map { it.toGrt(ctx) }
    }
}
