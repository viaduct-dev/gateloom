package com.example.resolvers

import com.example.AuthenticatedSupabaseClient
import com.example.OnboardingRequestUpdate
import com.example.buildUserError
import com.example.SmtpMailer
import com.example.SupabaseService
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.db.onboardingRequestRef
import viaduct.api.resolver.Resolver
import viaduct.api.grts.OnboardingRequestPayload

@Resolver
class ApproveOnboardingRequestResolver(
    private val supabaseService: SupabaseService,
    private val serviceClient: AuthenticatedSupabaseClient?,
    private val mailer: SmtpMailer,
) : MutationResolvers.ApproveOnboardingRequest() {
    override suspend fun resolve(ctx: Context): OnboardingRequestPayload {
        var onboardingRequest: viaduct.api.grts.OnboardingRequest? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            require(ctx.isAdmin) { "Admin required" }
            val id = ctx.arguments.id.internalID
            val note = ctx.arguments.note

            val svc = serviceClient ?: error("SUPABASE_SERVICE_ROLE_KEY not configured")

            val existing = svc.getOnboardingRequestById(id)
                ?: error("Onboarding request $id not found")

            // provider -> (externalUserId, externalUsername); skip providers with no username
            val identities = listOfNotNull(
                existing.github_username?.let { Triple("github", existing.github_user_id ?: it, it) },
                existing.discord_username?.let { Triple("discord", existing.discord_user_id ?: it, it) },
                existing.google_email?.let { Triple("google", it, it) },
            )
            for ((provider, userId, username) in identities) {
                svc.upsertExternalIdentity(existing.person_id, provider, userId, username, verified = true)
            }

            val entity = svc.updateOnboardingRequest(
                id,
                OnboardingRequestUpdate(
                    status = "APPROVED",
                    reviewedAt = java.time.Instant.now().toString(),
                    reviewedBy = ctx.userId,
                    reviewerNote = note,
                ),
            )

            val notificationEmail = existing.notification_email
            if (notificationEmail != null) {
                val publicUrl = supabaseService.publicSupabaseUrl
                mailer.send(
                    to = notificationEmail,
                    subject = "Your ViaAccess account has been approved",
                    body = "Your ViaAccess account has been approved.\n\nSign in at: $publicUrl"
                )
            }

            onboardingRequest = ctx.onboardingRequestRef(entity.id)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return OnboardingRequestPayload.Builder(ctx).userErrors(errors).onboardingRequest(onboardingRequest).build()
    }
}
