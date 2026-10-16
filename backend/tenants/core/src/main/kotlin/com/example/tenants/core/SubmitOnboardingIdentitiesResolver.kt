package com.example.tenants.core

import com.example.resolvers.*

import com.example.AuthenticatedSupabaseClient
import com.example.buildUserError
import com.example.tenants.core.resolverbases.MutationResolvers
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

            // Map structured input fields to DB column names, skipping nulls
            val fields = mapOf(
                "status" to "PENDING",
                "submitted_at" to java.time.Instant.now().toString(),
                "notification_email" to input.notificationEmail,
                "github_username" to input.githubUsername,
                "github_user_id" to input.githubUserId,
                "discord_username" to input.discordUsername,
                "discord_user_id" to input.discordUserId,
                "google_email" to input.googleEmail,
            ).filterValues { it != null }

            val body = fields.entries.joinToString(",", "{", "}") { (k, v) ->
                "\"$k\":\"${v!!.replace("\"", "\\\"")}\""
            }

            val entity = svc.updateOnboardingRequest(requestId, body)
            onboardingRequest = ctx.onboardingRequestRef(entity.id)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return OnboardingRequestPayload.Builder(ctx).userErrors(errors).onboardingRequest(onboardingRequest).build()
    }
}
