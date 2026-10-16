package com.example.tenants.core

import com.example.resolvers.*

import com.example.AuthenticatedSupabaseClient
import com.example.tenants.core.resolverbases.QueryResolvers
import com.example.db.onboardingRequestRef
import viaduct.api.resolver.Resolver
import viaduct.api.grts.OnboardingRequest

@Resolver
class MyOnboardingRequestResolver(
    private val serviceClient: AuthenticatedSupabaseClient?,
) : QueryResolvers.MyOnboardingRequest() {
    override suspend fun resolve(ctx: Context): OnboardingRequest? {
        val person = ctx.currentPerson() ?: return null
        val svc = serviceClient ?: error("SUPABASE_SERVICE_ROLE_KEY not configured")

        val existing = svc.getOnboardingRequestByPerson(person.id)
        if (existing != null) {
            return ctx.onboardingRequestRef(existing.id)
        }

        // New OAuth signup — if they have no admin-set identities, create a pending
        // onboarding request so they get gated to /onboard to fill in their details.
        val identities = ctx.authenticatedClient.getExternalIdentitiesForPerson(person.id)
        if (identities.isNotEmpty()) return null

        val request = svc.createOnboardingRequest(person.id)
        return ctx.onboardingRequestRef(request.id)
    }
}
