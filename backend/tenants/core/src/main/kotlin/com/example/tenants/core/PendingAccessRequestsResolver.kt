@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.tenants.core

import com.example.resolvers.*

import com.example.tenants.core.resolverbases.QueryResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import dev.viaduct.persistence.runtime.db.DbClient
import dev.viaduct.persistence.runtime.db.DbLookup
import dev.viaduct.persistence.runtime.db.PgGraphqlFilter
import viaduct.api.resolver.Resolver
import viaduct.api.grts.AccessRequest

@Resolver
class PendingAccessRequestsResolver(
    private val authService: ViaAccessAuthorizationService,
    private val dbClient: DbClient,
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

        val filter = PgGraphqlFilter.allOf(
            PgGraphqlFilter.eq("tenantName", tenantName),
            PgGraphqlFilter.eq("status", "PENDING"),
            if (isEditor) PgGraphqlFilter.empty() else PgGraphqlFilter.eq("requestedBy", ctx.userId),
        )
        return dbClient.lookup(ctx, DbLookup.where(AccessRequest.Reflection) { _: Unit -> filter }, Unit)
    }
}
