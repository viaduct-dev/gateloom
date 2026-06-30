package com.example.resolvers

import com.example.buildUserError
import com.example.SupabaseService
import com.example.resolvers.resolverbases.MutationResolvers
import io.ktor.client.HttpClient
import viaduct.api.resolver.Resolver
import viaduct.api.grts.RejectOnboardingRequestPayload

@Resolver
class RejectOnboardingRequestResolver(
    private val supabaseService: SupabaseService,
    private val httpClient: HttpClient,
) : MutationResolvers.RejectOnboardingRequest() {
    override suspend fun resolve(ctx: Context): RejectOnboardingRequestPayload {
        var onboardingRequest: viaduct.api.grts.OnboardingRequest? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            require(ctx.isAdmin) { "Admin required" }
            val svc = supabaseService.createServiceClient(httpClient)
                ?: error("SUPABASE_SERVICE_ROLE_KEY not configured")
            val id = ctx.arguments.id.internalID
            val note = ctx.arguments.note
            val nowStr = java.time.Instant.now().toString()
            val noteJson = note?.let { ",\"reviewer_note\":\"${it.replace("\"", "\\\"")}\"" } ?: ""
            val body = """{"status":"REJECTED","reviewed_at":"$nowStr","reviewed_by":"${ctx.userId}"$noteJson}"""
            val entity = svc.updateOnboardingRequest(id, body)
            onboardingRequest = entity.toGrt(ctx)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return RejectOnboardingRequestPayload.Builder(ctx).userErrors(errors).onboardingRequest(onboardingRequest).build()
    }
}
