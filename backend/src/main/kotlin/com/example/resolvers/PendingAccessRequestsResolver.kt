package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.subtree.accessRequestRef
import dev.viaduct.persistence.runtime.SubtreeClient
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import viaduct.api.resolver.Resolver
import viaduct.api.grts.AccessRequest

@Resolver
class PendingAccessRequestsResolver(
    private val authService: ViaAccessAuthorizationService,
    private val subtreeClient: SubtreeClient,
) : QueryResolvers.PendingAccessRequests() {
    override suspend fun resolve(ctx: Context): List<AccessRequest> {
        val tenantName = ctx.arguments.tenantName

        // EDITOR/OWNER can see all pending requests for this tenant.
        // REQUESTER (or plain authenticated user) gets only their own requests.
        // RLS enforces the same boundary at the DB level as a safety net.
        val isEditor = try {
            ctx.requireTenantPermission(authService, tenantName, TenantPermission.EDITOR)
            true
        } catch (_: Exception) {
            false
        }

        val requesterFilter = if (isEditor) "" else ", requestedBy: {eq: \$requestedBy}"
        val variableDefinitions =
            if (isEditor) "\$tenantName: String!" else "\$tenantName: String!, \$requestedBy: UUID!"
        val variables = buildJsonObject {
            put("tenantName", tenantName)
            if (!isEditor) put("requestedBy", ctx.userId)
        }
        return subtreeClient.fetchUuidIds(
            ctx = ctx,
            collectionField = "accessRequestCollection",
            arguments =
                "(filter: {tenantName: {eq: \$tenantName}, status: {eq: PENDING}$requesterFilter})",
            variableDefinitions = variableDefinitions,
            variables = variables,
        ).map(ctx::accessRequestRef)
    }
}
