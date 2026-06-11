package com.example.resolvers

import com.example.SupabaseService
import com.example.resolvers.resolverbases.QueryResolvers
import io.ktor.client.HttpClient
import viaduct.api.resolver.Resolver
import viaduct.api.grts.OnboardingRequest

@Resolver
class PendingOnboardingRequestsResolver(
    private val supabaseService: SupabaseService,
    private val httpClient: HttpClient,
) : QueryResolvers.PendingOnboardingRequests() {
    override suspend fun resolve(ctx: Context): List<OnboardingRequest> {
        require(ctx.isAdmin) { "Admin required" }
        val svc = supabaseService.createServiceClient(httpClient)
            ?: error("SUPABASE_SERVICE_ROLE_KEY not configured")
        return svc.getOnboardingRequestsByStatus("PENDING")
            .map { it.toGrt(ctx) }
    }
}
