package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import viaduct.api.resolver.Resolver
import viaduct.api.grts.OnboardingRequest

@Resolver
class MyOnboardingRequestResolver : QueryResolvers.MyOnboardingRequest() {
    override suspend fun resolve(ctx: Context): OnboardingRequest? {
        val person = ctx.currentPerson() ?: return null
        val existing = ctx.authenticatedClient.getOnboardingRequestByPerson(person.id)
        if (existing != null) return existing.toGrt(ctx)

        // New OAuth signup — if they have no admin-set identities, create a pending
        // onboarding request so they get gated to /onboard to fill in their details.
        val identities = ctx.authenticatedClient.getExternalIdentitiesForPerson(person.id)
        if (identities.isNotEmpty()) return null

        val request = ctx.authenticatedClient.createOnboardingRequest(person.id)
        return request.toGrt(ctx)
    }
}
