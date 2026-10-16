package com.example.tenants.core

import com.example.resolvers.*

import com.example.buildUserError
import com.example.tenants.core.resolverbases.MutationResolvers
import com.example.services.ViaAccessService
import com.example.db.externalIdentityRef
import viaduct.api.resolver.Resolver
import viaduct.api.grts.ExternalIdentityPayload

@Resolver
class SetIdentityResolver(
    private val viaAccessService: ViaAccessService,
) : MutationResolvers.SetIdentity() {
    override suspend fun resolve(ctx: Context): ExternalIdentityPayload {
        var externalIdentity: viaduct.api.grts.ExternalIdentity? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            require(ctx.isAdmin) { "Admin required" }
            val input = ctx.arguments.input
            val entity = viaAccessService.upsertExternalIdentity(
                ctx.authenticatedClient,
                personId = input.personId.internalID,
                provider = input.provider,
                externalUserId = input.externalUserId,
                externalUsername = input.externalUsername,
                verified = true
            )
            externalIdentity = ctx.externalIdentityRef(entity.id)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return ExternalIdentityPayload.Builder(ctx).userErrors(errors).externalIdentity(externalIdentity).build()
    }
}
