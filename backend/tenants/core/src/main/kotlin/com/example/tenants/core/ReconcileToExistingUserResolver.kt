package com.example.tenants.core

import com.example.resolvers.*

import com.example.buildUserError
import com.example.tenants.core.resolverbases.MutationResolvers
import com.example.services.UserService
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.ProviderUserViewPayload

@Resolver
class ReconcileToExistingUserResolver(
    private val viaAccessService: ViaAccessService,
    private val userService: UserService
) : MutationResolvers.ReconcileToExistingUser() {
    override suspend fun resolve(ctx: Context): ProviderUserViewPayload {
        var providerUserView: viaduct.api.grts.ProviderUserView? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            require(ctx.isAdmin) { "Admin required" }
            val input = ctx.arguments.input
            val identity = viaAccessService.upsertExternalIdentity(
                ctx.authenticatedClient,
                personId = input.personId,
                provider = input.provider,
                externalUserId = input.externalUserId,
                externalUsername = input.externalUsername
            )
            val person = ctx.authenticatedClient.getPersonById(input.personId)
            val user = person?.auth_user_id?.let { userService.getUserById(ctx.authenticatedClient, it) }
            providerUserView = viaduct.api.grts.ProviderUserView.Builder(ctx)
                .provider(identity.provider)
                .externalUserId(identity.external_user_id)
                .externalUsername(identity.external_username)
                .linkedUserId(identity.person_id)
                .linkedUserEmail(user?.email)
                .verified(identity.verified_at != null)
                .build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return ProviderUserViewPayload.Builder(ctx).userErrors(errors).providerUserView(providerUserView).build()
    }
}
