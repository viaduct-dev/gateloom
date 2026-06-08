package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import viaduct.api.resolver.Resolver
import viaduct.api.grts.OnboardingRequest

@Resolver
class MyOnboardingRequestResolver : QueryResolvers.MyOnboardingRequest() {
    override suspend fun resolve(ctx: Context): OnboardingRequest? {
        val person = ctx.currentPerson() ?: return null
        return ctx.authenticatedClient.getOnboardingRequestByPerson(person.id)?.toGrt(ctx)
    }
}
