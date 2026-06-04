package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.AsanaProject

@Resolver
class RegisterAsanaProjectResolver(
    private val viaAccessService: ViaAccessService,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.RegisterAsanaProject() {
    override suspend fun resolve(ctx: Context): AsanaProject {
        ctx.requireTenantPermission(authService, "asana", TenantPermission.EDITOR)

        val input = ctx.arguments.input
        val (group, project) = viaAccessService.createAsanaProjectGroup(
            ctx.authenticatedClient, input.gid, input.name
        )
        return project.toGrt(ctx, group)
    }
}
