package com.example.resolvers

import com.example.SupabaseService
import com.example.resolvers.resolverbases.MutationResolvers
import io.ktor.client.HttpClient
import viaduct.api.resolver.Resolver
import viaduct.api.grts.OnboardingRequest

@Resolver
class ApproveOnboardingRequestResolver(
    private val supabaseService: SupabaseService,
    private val httpClient: HttpClient,
) : MutationResolvers.ApproveOnboardingRequest() {
    override suspend fun resolve(ctx: Context): OnboardingRequest {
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
            svc.upsertExternalIdentity(existing.person_id, provider, userId, username)
        }

        val nowStr = java.time.Instant.now().toString()
        val noteJson = note?.let { ",\"reviewer_note\":\"${it.replace("\"", "\\\"")}\"" } ?: ""
        val body = """{"status":"APPROVED","reviewed_at":"$nowStr","reviewed_by":"${ctx.userId}"$noteJson}"""
        val entity = svc.updateOnboardingRequest(id, body)
        return entity.toGrt(ctx)
    }
}
