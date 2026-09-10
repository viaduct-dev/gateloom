package com.example.resolvers

import com.example.AuthenticatedSupabaseClient
import com.example.OnboardingRequestUpdate
import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.db.onboardingRequestRef
import viaduct.api.resolver.Resolver
import viaduct.api.grts.OnboardingRequestPayload

@Resolver
class RejectOnboardingRequestResolver(
    private val serviceClient: AuthenticatedSupabaseClient?,
) : MutationResolvers.RejectOnboardingRequest() {
    override suspend fun resolve(ctx: Context): OnboardingRequestPayload {
        var onboardingRequest: viaduct.api.grts.OnboardingRequest? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            require(ctx.isAdmin) { "Admin required" }
            val svc = serviceClient ?: error("SUPABASE_SERVICE_ROLE_KEY not configured")
            val id = ctx.arguments.id.internalID
            val note = ctx.arguments.note
            val entity = svc.updateOnboardingRequest(
                id,
                OnboardingRequestUpdate(
                    status = "REJECTED",
                    reviewedAt = java.time.Instant.now().toString(),
                    reviewedBy = ctx.userId,
                    reviewerNote = note,
                ),
            )
            onboardingRequest = ctx.onboardingRequestRef(entity.id)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return OnboardingRequestPayload.Builder(ctx).userErrors(errors).onboardingRequest(onboardingRequest).build()
    }
}
