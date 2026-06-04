package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.resolver.Resolver
import viaduct.api.grts.AccessRequest
import viaduct.api.grts.AccessRequestStatus

@Resolver
class RequestGroupAccessResolver(
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.RequestGroupAccess() {
    override suspend fun resolve(ctx: Context): AccessRequest {
        val input = ctx.arguments.input
        val assetId = input.assetId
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
        val isGroupMember = groupMembers.any { it.person_id in callerPersonIds }
        if (!isGroupMember) {
            error("You must be a member of the group to request access on its behalf")
        }

        val available = availablePermissionsFor(externalGroup.group_type)
        if (input.requestedPermission !in available) {
            error("Invalid permission '${input.requestedPermission}' for group type ${externalGroup.group_type}. Valid: $available")
        }

        val entity = ctx.authenticatedClient.createAccessRequest(
            tenantName = externalGroup.tenant_name,
            externalGroupId = assetId,
            groupId = groupId,
            requestedPermission = input.requestedPermission,
            requestedBy = ctx.userId,
        )

        ctx.authenticatedClient.insertAuditEvent(
            actorId = ctx.userId,
            eventType = "ACCESS_REQUEST_CREATED",
            targetType = "AccessRequest",
            targetId = entity.id,
            after = """{"status":"PENDING","requested_permission":"${input.requestedPermission}"}""",
        )

        return entity.toGrt(ctx)
    }
}
