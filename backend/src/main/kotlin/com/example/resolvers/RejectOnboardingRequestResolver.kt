package com.example.resolvers

import com.example.SupabaseService
import com.example.resolvers.resolverbases.MutationResolvers
import io.ktor.client.HttpClient
import viaduct.api.resolver.Resolver
import viaduct.api.grts.OnboardingRequest

@Resolver
class RejectOnboardingRequestResolver(
    private val supabaseService: SupabaseService,
    private val httpClient: HttpClient,
) : MutationResolvers.RejectOnboardingRequest() {
    override suspend fun resolve(ctx: Context): OnboardingRequest {
        require(ctx.isAdmin) { "Admin required" }
        val svc = supabaseService.createServiceClient(httpClient)
            ?: error("SUPABASE_SERVICE_ROLE_KEY not configured")
        val id = ctx.arguments.id.internalID
        val note = ctx.arguments.note
        val nowStr = java.time.Instant.now().toString()
        val noteJson = note?.let { ",\"reviewer_note\":\"${it.replace("\"", "\\\"")}\"" } ?: ""
        val body = """{"status":"REJECTED","reviewed_at":"$nowStr","reviewed_by":"${ctx.userId}"$noteJson}"""
        val entity = svc.updateOnboardingRequest(id, body)
        return entity.toGrt(ctx)
    }
}
