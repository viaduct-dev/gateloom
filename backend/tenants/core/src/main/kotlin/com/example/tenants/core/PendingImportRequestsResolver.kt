@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.tenants.core

import com.example.resolvers.*

import com.example.tenants.core.resolverbases.QueryResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import dev.viaduct.persistence.runtime.db.DbClient
import dev.viaduct.persistence.runtime.db.DbLookup
import dev.viaduct.persistence.runtime.db.PgGraphqlFilter
import viaduct.api.grts.ImportRequest
import viaduct.api.resolver.Resolver

@Resolver
class PendingImportRequestsResolver(
    private val authService: ViaAccessAuthorizationService,
    private val dbClient: DbClient,
) : QueryResolvers.PendingImportRequests() {
    override suspend fun resolve(ctx: Context): List<ImportRequest> {
        val tenantName = ctx.arguments.tenantName
        ctx.requireTenantPermission(authService, tenantName, TenantPermission.EDITOR)
        val filter = PgGraphqlFilter.allOf(
            PgGraphqlFilter.eq("tenantName", tenantName),
            PgGraphqlFilter.eq("status", "PENDING"),
        )
        return dbClient.lookup(ctx, DbLookup.where(ImportRequest.Reflection) { _: Unit -> filter }, Unit)
    }
}
