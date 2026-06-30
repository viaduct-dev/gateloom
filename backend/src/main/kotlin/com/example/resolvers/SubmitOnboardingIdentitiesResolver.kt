package com.example.resolvers

import com.example.buildUserError
import com.example.SupabaseService
import com.example.resolvers.resolverbases.MutationResolvers
import io.ktor.client.HttpClient
import viaduct.api.resolver.Resolver
import viaduct.api.grts.SubmitOnboardingIdentitiesPayload

@Resolver
class SubmitOnboardingIdentitiesResolver(
    private val supabaseService: SupabaseService,
    private val httpClient: HttpClient,
) : MutationResolvers.SubmitOnboardingIdentities() {
    override suspend fun resolve(ctx: Context): SubmitOnboardingIdentitiesPayload {
        var onboardingRequest: viaduct.api.grts.OnboardingRequest? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            val person = ctx.requireCurrentPerson()
            val input = ctx.arguments.input
            val svc = supabaseService.createServiceClient(httpClient)
                ?: error("SUPABASE_SERVICE_ROLE_KEY not configured")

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
            onboardingRequest = entity.toGrt(ctx)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return SubmitOnboardingIdentitiesPayload.Builder(ctx).userErrors(errors).onboardingRequest(onboardingRequest).build()
    }
}
