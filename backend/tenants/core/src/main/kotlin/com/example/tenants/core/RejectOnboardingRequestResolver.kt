package com.example.tenants.core

import com.example.resolvers.*

import com.example.AuthenticatedSupabaseClient
import com.example.buildUserError
import com.example.tenants.core.resolverbases.MutationResolvers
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
            val nowStr = java.time.Instant.now().toString()
            val noteJson = note?.let { ",\"reviewer_note\":\"${it.replace("\"", "\\\"")}\"" } ?: ""
            val body = """{"status":"REJECTED","reviewed_at":"$nowStr","reviewed_by":"${ctx.userId}"$noteJson}"""
            val entity = svc.updateOnboardingRequest(id, body)
            onboardingRequest = ctx.onboardingRequestRef(entity.id)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return OnboardingRequestPayload.Builder(ctx).userErrors(errors).onboardingRequest(onboardingRequest).build()
    }
}
