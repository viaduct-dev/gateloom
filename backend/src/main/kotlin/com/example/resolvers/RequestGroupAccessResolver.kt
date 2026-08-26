package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.AccessRequestService
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.subtree.accessRequestRef
import viaduct.api.resolver.Resolver
import viaduct.api.grts.AccessRequestPayload

@Resolver
class RequestGroupAccessResolver(
    private val authService: ViaAccessAuthorizationService,
    private val accessRequestService: AccessRequestService,
) : MutationResolvers.RequestGroupAccess() {
    override suspend fun resolve(ctx: Context): AccessRequestPayload {
        var accessRequest: viaduct.api.grts.AccessRequest? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            val input = ctx.arguments.input
            val assetId = input.assetId.internalID
            val groupId = input.groupId.internalID

            val externalGroup = ctx.authenticatedClient.getExternalGroupById(assetId)
                ?: error("External group not found: $assetId")

            if (!externalGroup.requestable) {
                error("External group is not available for self-service access requests")
            }

            // Require at least REQUESTER on this external group's tenant
            ctx.requireTenantPermission(authService, externalGroup.tenant_name, TenantPermission.REQUESTER)

            // Caller must be a member of the group they are requesting access for —
            // prevents requesting elevated access on behalf of groups they don't belong to.
            val callerPersons = ctx.authenticatedClient.getPersonsByAuthUserId(listOf(ctx.userId))
            val callerPersonIds = callerPersons.map { it.id }.toSet()
            val groupMembers = ctx.authenticatedClient.getGroupMembers(groupId)
            if (groupMembers.none { it.person_id in callerPersonIds }) {
                error("You must be a member of the group to request access on its behalf")
            }

            val available = availablePermissionsFor(externalGroup.group_type)
            if (input.requestedPermission !in available) {
                error("Invalid permission '${input.requestedPermission}' for group type ${externalGroup.group_type}. Valid: $available")
            }

            val entity = accessRequestService.submit(
                client = ctx.authenticatedClient,
                tenantName = externalGroup.tenant_name,
                externalGroupId = assetId,
                groupId = groupId,
                requestedPermission = input.requestedPermission,
                requestedBy = ctx.userId,
            )
            accessRequest = ctx.accessRequestRef(entity.id)
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
        }
        return AccessRequestPayload.Builder(ctx).userErrors(errors).accessRequest(accessRequest).build()
    }
}

internal fun availablePermissionsFor(groupType: String): List<String> = when (groupType) {
    "GITHUB_TEAM" -> listOf("MEMBER", "MAINTAINER")
    "GITHUB_ORG" -> listOf("MEMBER")
    "ASANA_PROJECT" -> listOf("COMMENTER", "EDITOR", "MANAGER")
    else -> listOf("MEMBER")
}
