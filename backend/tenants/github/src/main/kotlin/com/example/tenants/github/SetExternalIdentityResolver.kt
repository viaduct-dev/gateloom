package com.example.tenants.github

import com.example.resolvers.*

import com.example.buildUserError
import com.example.tenants.github.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import com.example.db.externalIdentityRef
import viaduct.api.resolver.Resolver
import viaduct.api.grts.ExternalIdentityPayload

@Resolver
class SetExternalIdentityResolver(
    private val viaAccessService: ViaAccessService,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.SetExternalIdentity() {
    override suspend fun resolve(ctx: Context): ExternalIdentityPayload {
        var externalIdentity: viaduct.api.grts.ExternalIdentity? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            ctx.requireTenantPermission(authService, "github", TenantPermission.EDITOR)

            val input = ctx.arguments.input
            val entity = viaAccessService.upsertExternalIdentity(
                ctx.authenticatedClient,
                personId = input.personId,
                provider = "github",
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
