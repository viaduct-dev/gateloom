package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import viaduct.api.resolver.Resolver
import viaduct.api.grts.OnboardingRequest

@Resolver
class SubmitOnboardingIdentitiesResolver : MutationResolvers.SubmitOnboardingIdentities() {
    override suspend fun resolve(ctx: Context): OnboardingRequest {
        val person = ctx.requireCurrentPerson()
        val input = ctx.arguments.input

        val existing = ctx.authenticatedClient.getOnboardingRequestByPerson(person.id)
        val requestId = existing?.id ?: ctx.authenticatedClient.createOnboardingRequest(person.id).id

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

        val entity = ctx.authenticatedClient.updateOnboardingRequest(requestId, body)
        return entity.toGrt(ctx)
    }
}
