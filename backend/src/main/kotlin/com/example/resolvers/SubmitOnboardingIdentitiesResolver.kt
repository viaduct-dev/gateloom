package com.example.resolvers

import com.example.AuthenticatedSupabaseClient
import com.example.OnboardingRequestUpdate
import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.db.onboardingRequestRef
import viaduct.api.resolver.Resolver
import viaduct.api.grts.OnboardingRequestPayload

@Resolver
class SubmitOnboardingIdentitiesResolver(
    private val serviceClient: AuthenticatedSupabaseClient?,
) : MutationResolvers.SubmitOnboardingIdentities() {
    override suspend fun resolve(ctx: Context): OnboardingRequestPayload {
        var onboardingRequest: viaduct.api.grts.OnboardingRequest? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            val person = ctx.requireCurrentPerson()
            val input = ctx.arguments.input
            val svc = serviceClient ?: error("SUPABASE_SERVICE_ROLE_KEY not configured")

            val existing = svc.getOnboardingRequestByPerson(person.id)
            val requestId = existing?.id ?: svc.createOnboardingRequest(person.id).id

            val entity = svc.updateOnboardingRequest(
                requestId,
                OnboardingRequestUpdate(
                    status = "PENDING",
                    submittedAt = java.time.Instant.now().toString(),
                    notificationEmail = input.notificationEmail,
                    githubUsername = input.githubUsername,
                    githubUserId = input.githubUserId,
                    discordUsername = input.discordUsername,
                    discordUserId = input.discordUserId,
                    googleEmail = input.googleEmail,
                ),
            )
            onboardingRequest = ctx.onboardingRequestRef(entity.id)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return OnboardingRequestPayload.Builder(ctx).userErrors(errors).onboardingRequest(onboardingRequest).build()
    }
}
