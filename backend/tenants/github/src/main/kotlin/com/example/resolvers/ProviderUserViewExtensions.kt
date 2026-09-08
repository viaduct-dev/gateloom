package com.example.resolvers

import com.example.AuthenticatedSupabaseClient
import com.example.services.ViaAccessService
import viaduct.api.context.ExecutionContext
import viaduct.api.grts.ProviderUserView

// Duplicated (thin GRT shim only) from tenants:db's original ProviderUserViewExtensions.kt when
// tenants:github was stood up: the data-fetching part lives in libs:db-shared's
// fetchProviderUserViewData, genuinely shared; only this GRT-construction step is duplicated.

suspend fun buildProviderUserViews(
    ctx: ExecutionContext,
    client: AuthenticatedSupabaseClient,
    viaAccessService: ViaAccessService,
    groupIds: List<String>,
    provider: String,
): List<ProviderUserView> =
    fetchProviderUserViewData(client, viaAccessService, groupIds, provider).map { data ->
        ProviderUserView.Builder(ctx)
            .provider(data.provider)
            .externalUserId(data.externalUserId)
            .externalUsername(data.externalUsername)
            .linkedUserId(data.linkedUserId)
            .linkedUserEmail(data.linkedUserEmail)
            .verified(data.verified)
            .build()
    }
