package com.example.resolvers

import com.example.SupabaseService
import com.example.resolvers.resolverbases.QueryResolvers
import io.ktor.client.HttpClient
import viaduct.api.resolver.Resolver
import viaduct.api.grts.OnboardingRequest

@Resolver
class MyOnboardingRequestResolver(
    private val supabaseService: SupabaseService,
    private val httpClient: HttpClient,
) : QueryResolvers.MyOnboardingRequest() {
    override suspend fun resolve(ctx: Context): OnboardingRequest? {
        val person = ctx.currentPerson() ?: return null
        val svc = supabaseService.createServiceClient(httpClient)
            ?: error("SUPABASE_SERVICE_ROLE_KEY not configured")

        val existing = svc.getOnboardingRequestByPerson(person.id)
        if (existing != null) return existing.toGrt(ctx)

        // New OAuth signup — if they have no admin-set identities, create a pending
        // onboarding request so they get gated to /onboard to fill in their details.
        val identities = ctx.authenticatedClient.getExternalIdentitiesForPerson(person.id)
        if (identities.isNotEmpty()) return null

        val request = svc.createOnboardingRequest(person.id)
        return request.toGrt(ctx)
    }
}
