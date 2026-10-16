package com.example.tenants.core

import com.example.resolvers.*

import com.example.AuthenticatedSupabaseClient
import com.example.buildUserError
import com.example.SupabaseService
import com.example.tenants.core.resolverbases.MutationResolvers
import com.example.db.personRef
import viaduct.api.resolver.Resolver
import viaduct.api.grts.PersonPayload

@Resolver
class InviteUserResolver(
    private val supabaseService: SupabaseService,
    private val serviceClient: AuthenticatedSupabaseClient?,
) : MutationResolvers.InviteUser() {
    override suspend fun resolve(ctx: Context): PersonPayload {
        var person: viaduct.api.grts.Person? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            require(ctx.isAdmin) { "Admin required" }
            val email = ctx.arguments.email
            val displayName = ctx.arguments.displayName ?: email

            val publicUrl = supabaseService.publicSupabaseUrl

            // Use the service role client for all DB operations — bypasses RLS and FK checks on auth.users
            val svc = serviceClient ?: error("SUPABASE_SERVICE_ROLE_KEY not configured")

            // Create or fetch the person record
            val personEntity = svc.upsertPersonByEmail(email, displayName)

            // Create auth user if they don't already have one
            if (personEntity.auth_user_id == null) {
                svc.createAuthUserForPerson(email, personEntity.id, supabaseService.serviceRoleKey, supabaseService.serviceRoleJwt)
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
            svc.sendMagicLinkInvite(email, redirectTo, supabaseService.serviceRoleKey, supabaseService.supabaseKey, supabaseService.serviceRoleJwt)

            person = ctx.personRef(personEntity.id)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return PersonPayload.Builder(ctx).userErrors(errors).person(person).build()
    }
}
