package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.subtree.onboardingRequestRef
import dev.viaduct.persistence.runtime.SubtreeClient
import viaduct.api.resolver.Resolver
import viaduct.api.grts.OnboardingRequest

@Resolver
class PendingOnboardingRequestsResolver(
    private val subtreeClient: SubtreeClient,
) : QueryResolvers.PendingOnboardingRequests() {
    override suspend fun resolve(ctx: Context): List<OnboardingRequest> {
        require(ctx.isAdmin) { "Admin required" }
        return subtreeClient.fetchUuidIds(
            ctx = ctx,
            collectionField = "onboardingRequestCollection",
            arguments = "(filter: {status: {eq: PENDING}})",
        ).map(ctx::onboardingRequestRef)
    }
}
