package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.GitHubOrg

@Resolver
class RegisterGitHubOrgResolver(
    private val viaAccessService: ViaAccessService,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.RegisterGitHubOrg() {
    override suspend fun resolve(ctx: Context): GitHubOrg {
        ctx.requireTenantPermission(authService, "github", TenantPermission.EDITOR)
        val input = ctx.arguments.input
        val (group, org) = viaAccessService.createGitHubOrgGroup(ctx.authenticatedClient, input.org, input.name)
        return org.toGrt(ctx, group)
    }
}
