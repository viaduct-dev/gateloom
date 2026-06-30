package com.example.resolvers

import com.example.buildUserError
import com.example.SmtpMailer
import com.example.SupabaseService
import com.example.resolvers.resolverbases.MutationResolvers
import viaduct.api.resolver.Resolver
import viaduct.api.grts.ApproveOnboardingRequestPayload

@Resolver
class ApproveOnboardingRequestResolver(
    private val supabaseService: SupabaseService,
    private val serviceClient: AuthenticatedSupabaseClient?,
    private val mailer: SmtpMailer,
) : MutationResolvers.ApproveOnboardingRequest() {
    override suspend fun resolve(ctx: Context): ApproveOnboardingRequestPayload {
        var onboardingRequest: viaduct.api.grts.OnboardingRequest? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            require(ctx.isAdmin) { "Admin required" }
            val id = ctx.arguments.id.internalID
            val note = ctx.arguments.note

            // Use service role client so we can write external_identities for any person
            val svc = supabaseService.createServiceClient(httpClient)
                ?: error("SUPABASE_SERVICE_ROLE_KEY not configured")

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

            val nowStr = java.time.Instant.now().toString()
            val noteJson = note?.let { ",\"reviewer_note\":\"${it.replace("\"", "\\\"")}\"" } ?: ""
            val body = """{"status":"APPROVED","reviewed_at":"$nowStr","reviewed_by":"${ctx.userId}"$noteJson}"""
            val entity = svc.updateOnboardingRequest(id, body)

            // Send approval notification to the notification email if provided
            val notificationEmail = existing.notification_email
            if (notificationEmail != null && System.getenv("SMTP_HOST") != null) {
                val publicUrl = System.getenv("SUPABASE_PUBLIC_URL") ?: supabaseService.supabaseUrl
                SmtpMailer.send(
                    to = notificationEmail,
                    subject = "Your ViaAccess account has been approved",
                    body = "Your ViaAccess account has been approved.\n\nSign in at: $publicUrl"
                )
            }

            onboardingRequest = entity.toGrt(ctx)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return ApproveOnboardingRequestPayload.Builder(ctx).userErrors(errors).onboardingRequest(onboardingRequest).build()
    }
}
