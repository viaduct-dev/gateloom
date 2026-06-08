package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import viaduct.api.resolver.Resolver
import viaduct.api.grts.OnboardingRequest

@Resolver
class PendingOnboardingRequestsResolver : QueryResolvers.PendingOnboardingRequests() {
    override suspend fun resolve(ctx: Context): List<OnboardingRequest> {
        require(ctx.isAdmin) { "Admin required" }
        return ctx.authenticatedClient.getOnboardingRequestsByStatus("PENDING")
            .map { it.toGrt(ctx) }
    }
}
