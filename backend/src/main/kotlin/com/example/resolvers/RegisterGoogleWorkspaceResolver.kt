package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.RegisterGoogleWorkspacePayload

@Resolver
class RegisterGoogleWorkspaceResolver(
    private val viaAccessService: ViaAccessService,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.RegisterGoogleWorkspace() {
    override suspend fun resolve(ctx: Context): RegisterGoogleWorkspacePayload {
        var googleWorkspace: viaduct.api.grts.GoogleWorkspace? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            ctx.requireTenantPermission(authService, "google", TenantPermission.EDITOR)

            val input = ctx.arguments.input
            val (group, google) = viaAccessService.createGoogleOrgGroup(
                ctx.authenticatedClient, input.domain, input.name
            )
            googleWorkspace = google.toGrt(ctx, group)
            return RegisterGoogleWorkspacePayload.Builder(ctx).userErrors(errors).googleWorkspace(googleWorkspace).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
            return RegisterGoogleWorkspacePayload.Builder(ctx).userErrors(errors).build()
        }
    }
}
