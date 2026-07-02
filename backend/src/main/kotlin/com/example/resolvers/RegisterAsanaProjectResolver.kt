package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.RegisterAsanaProjectPayload

@Resolver
class RegisterAsanaProjectResolver(
    private val viaAccessService: ViaAccessService,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.RegisterAsanaProject() {
    override suspend fun resolve(ctx: Context): RegisterAsanaProjectPayload {
        var asanaProject: viaduct.api.grts.AsanaProject? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            ctx.requireTenantPermission(authService, "asana", TenantPermission.EDITOR)

            val input = ctx.arguments.input
            val (group, project) = viaAccessService.createAsanaProjectGroup(
                ctx.authenticatedClient, input.gid, input.name
            )
            asanaProject = project.toGrt(ctx, group)
            return RegisterAsanaProjectPayload.Builder(ctx).userErrors(errors).asanaProject(asanaProject).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
            return RegisterAsanaProjectPayload.Builder(ctx).userErrors(errors).build()
        }
    }
}
