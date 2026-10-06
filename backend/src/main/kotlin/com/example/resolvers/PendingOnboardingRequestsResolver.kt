package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.db.onboardingRequestRef
import dev.viaduct.persistence.runtime.db.PgGraphqlFilter
import viaduct.api.resolver.Resolver
import viaduct.api.grts.OnboardingRequest

@Resolver
class PendingOnboardingRequestsResolver : QueryResolvers.PendingOnboardingRequests() {
    override suspend fun resolve(ctx: Context): List<OnboardingRequest> {
        require(ctx.isAdmin) { "Admin required" }
        return ctx.authenticatedClient.selectNodeIds(
            type = "OnboardingRequest",
            filter = PgGraphqlFilter.eq("status", "PENDING"),
        ).map(ctx::onboardingRequestRef)
    }
}
