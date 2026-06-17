package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.AsanaProjectMembership

@Resolver
class CreateAsanaProjectPolicyResolver(
    private val platform: AsanaPlatform,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.CreateAsanaProjectMembership() {
    override suspend fun resolve(ctx: Context): AsanaProjectMembership {
        platform.requireEditorPermission(ctx, authService)
        val input = ctx.arguments.input
        return platform.createMembership(
            ctx.authenticatedClient, ctx,
            input.externalGroupId.internalID, input.groupId.internalID, input.permission.name,
        )
    }
}
