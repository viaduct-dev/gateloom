package com.example.resolvers

import com.example.buildUserError
import com.example.SupabaseService
import com.example.resolvers.resolverbases.MutationResolvers
import io.ktor.client.HttpClient
import viaduct.api.resolver.Resolver
import viaduct.api.grts.InviteUserPayload

@Resolver
class InviteUserResolver(
    private val supabaseService: SupabaseService,
    private val httpClient: HttpClient,
) : MutationResolvers.InviteUser() {
    override suspend fun resolve(ctx: Context): InviteUserPayload {
        var person: viaduct.api.grts.Person? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            require(ctx.isAdmin) { "Admin required" }
            val email = ctx.arguments.email
            val displayName = ctx.arguments.displayName ?: email

            val publicUrl = System.getenv("SUPABASE_PUBLIC_URL")
                ?: System.getenv("SUPABASE_URL")
                ?: error("SUPABASE_PUBLIC_URL not configured")

            // Use the service role client for all DB operations — bypasses RLS and FK checks on auth.users
            val svc = supabaseService.createServiceClient(httpClient)
                ?: error("SUPABASE_SERVICE_ROLE_KEY not configured")

            // Create or fetch the person record
            val personEntity = svc.upsertPersonByEmail(email, displayName)

            // Create auth user if they don't already have one
            if (personEntity.auth_user_id == null) {
                svc.createAuthUserForPerson(email, personEntity.id, supabaseService.serviceRoleKey)
            }

            // Only require onboarding if the person has no existing external identities.
            // If they've already onboarded, just send the magic link — no approval loop needed.
            val hasIdentities = svc.getExternalIdentitiesForPerson(personEntity.id).isNotEmpty()
            if (!hasIdentities) {
                val existingRequest = svc.getOnboardingRequestByPerson(personEntity.id)
                if (existingRequest == null) {
                    svc.createOnboardingRequest(personEntity.id)
                }
            }

            // Send magic link via OTP (actually delivers the email)
            // Redirect to /onboard if first-time, else straight to the app
            val redirectTo = if (!hasIdentities) "$publicUrl/onboard" else publicUrl
            svc.sendMagicLinkInvite(email, redirectTo, supabaseService.serviceRoleKey, supabaseService.supabaseKey)

            person = personEntity.toGrt(ctx)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return InviteUserPayload.Builder(ctx).userErrors(errors).person(person).build()
    }
}
