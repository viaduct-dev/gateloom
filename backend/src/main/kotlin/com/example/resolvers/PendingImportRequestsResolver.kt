package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.subtree.importRequestRef
import dev.viaduct.persistence.runtime.SubtreeClient
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import viaduct.api.grts.ImportRequest
import viaduct.api.resolver.Resolver

@Resolver
class PendingImportRequestsResolver(
    private val authService: ViaAccessAuthorizationService,
    private val subtreeClient: SubtreeClient,
) : QueryResolvers.PendingImportRequests() {
    override suspend fun resolve(ctx: Context): List<ImportRequest> {
        val tenantName = ctx.arguments.tenantName
        ctx.requireTenantPermission(authService, tenantName, TenantPermission.EDITOR)
        return subtreeClient.fetchUuidIds(
            ctx = ctx,
            collectionField = "importRequestCollection",
            arguments = "(filter: {tenantName: {eq: \$tenantName}, status: {eq: PENDING}})",
            variableDefinitions = "\$tenantName: String!",
            variables = buildJsonObject { put("tenantName", tenantName) },
        ).map(ctx::importRequestRef)
    }
}
