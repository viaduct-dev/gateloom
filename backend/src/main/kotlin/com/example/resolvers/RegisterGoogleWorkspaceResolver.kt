package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GoogleWorkspace

@Resolver
class RegisterGoogleWorkspaceResolver(
    private val viaAccessService: ViaAccessService,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.RegisterGoogleWorkspace() {
    override suspend fun resolve(ctx: Context): GoogleWorkspace {
        ctx.requireTenantPermission(authService, "google", TenantPermission.EDITOR)

        val input = ctx.arguments.input
        val (group, google) = viaAccessService.createGoogleOrgGroup(
            ctx.authenticatedClient, input.domain, input.name
        )
        return google.toGrt(ctx, group)
    }
}
