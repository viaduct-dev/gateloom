package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.RegisterGitHubOrgPayload

@Resolver
class RegisterGitHubOrgResolver(
    private val viaAccessService: ViaAccessService,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.RegisterGitHubOrg() {
    override suspend fun resolve(ctx: Context): RegisterGitHubOrgPayload {
        var gitHubOrg: viaduct.api.grts.GitHubOrg? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            ctx.requireTenantPermission(authService, "github", TenantPermission.EDITOR)
            val input = ctx.arguments.input
            val (group, org) = viaAccessService.createGitHubOrgGroup(ctx.authenticatedClient, input.org, input.name)
            gitHubOrg = org.toGrt(ctx, group)
            return RegisterGitHubOrgPayload.Builder(ctx).userErrors(errors).gitHubOrg(gitHubOrg).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
            return RegisterGitHubOrgPayload.Builder(ctx).userErrors(errors).build()
        }
    }
}
