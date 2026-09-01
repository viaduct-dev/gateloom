package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.db.onboardingRequestRef
import dev.viaduct.persistence.runtime.db.DbClient
import viaduct.api.resolver.Resolver
import viaduct.api.grts.OnboardingRequest

@Resolver
class PendingOnboardingRequestsResolver(
    private val dbClient: DbClient,
) : QueryResolvers.PendingOnboardingRequests() {
    override suspend fun resolve(ctx: Context): List<OnboardingRequest> {
        require(ctx.isAdmin) { "Admin required" }
        return dbClient.fetchUuidIds(
            ctx = ctx,
            collectionField = "onboardingRequestCollection",
            arguments = "(filter: {status: {eq: PENDING}})",
        ).map(ctx::onboardingRequestRef)
    }
}
