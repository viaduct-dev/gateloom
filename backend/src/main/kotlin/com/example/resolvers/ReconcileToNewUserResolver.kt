package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.ReconcileToNewUserPayload

@Resolver
class ReconcileToNewUserResolver(
    private val viaAccessService: ViaAccessService
) : MutationResolvers.ReconcileToNewUser() {
    override suspend fun resolve(ctx: Context): ReconcileToNewUserPayload {
        var providerUserView: viaduct.api.grts.ProviderUserView? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            val input = ctx.arguments.input
            val (personId, identity) = viaAccessService.inviteAndLinkUser(
                ctx.authenticatedClient,
                email = input.email,
                provider = input.provider,
                externalUserId = input.externalUserId,
                externalUsername = input.externalUsername
            )
            providerUserView = viaduct.api.grts.ProviderUserView.Builder(ctx)
                .provider(identity.provider)
                .externalUserId(identity.external_user_id)
                .externalUsername(identity.external_username)
                .linkedUserId(personId)
                .linkedUserEmail(input.email)
                .verified(false)
                .build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return ReconcileToNewUserPayload.Builder(ctx).userErrors(errors).providerUserView(providerUserView).build()
    }
}
