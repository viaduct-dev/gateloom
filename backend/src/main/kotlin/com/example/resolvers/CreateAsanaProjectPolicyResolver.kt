package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.CreateAsanaProjectMembershipPayload

@Resolver
class CreateAsanaProjectPolicyResolver(
    private val platform: AsanaPlatform,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.CreateAsanaProjectMembership() {
    override suspend fun resolve(ctx: Context): CreateAsanaProjectMembershipPayload {
        var asanaProjectMembership: viaduct.api.grts.AsanaProjectMembership? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            platform.requireEditorPermission(ctx, authService)
            val input = ctx.arguments.input
            asanaProjectMembership = platform.createMembership(
                ctx.authenticatedClient, ctx,
                input.externalGroupId.internalID, input.groupId.internalID, input.permission.name,
            )
            return CreateAsanaProjectMembershipPayload.Builder(ctx).userErrors(errors).asanaProjectMembership(asanaProjectMembership).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
            return CreateAsanaProjectMembershipPayload.Builder(ctx).userErrors(errors).build()
        }
    }
}
