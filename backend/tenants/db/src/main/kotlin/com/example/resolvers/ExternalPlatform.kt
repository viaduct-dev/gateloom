package com.example.resolvers

import com.example.AuthenticatedSupabaseClient
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.context.ExecutionContext

/**
 * Captures the per-platform variation for asset registration, membership CRUD,
 * and list queries. Resolvers delegate to a platform implementation rather than
 * each duplicating the same permission check + service call + toGrt pattern.
 *
 * GrtAsset     — the Viaduct GRT type for the external asset (e.g. GitHubTeam)
 * GrtMembership — the Viaduct GRT type for a membership on that asset (e.g. GitHubTeamMembership)
 */
interface ExternalPlatform<GrtAsset, GrtMembership> {

    val tenantName: String

    suspend fun listAssets(
        client: AuthenticatedSupabaseClient,
        ctx: ExecutionContext,
    ): List<GrtAsset>

    suspend fun listMemberships(
        client: AuthenticatedSupabaseClient,
        ctx: ExecutionContext,
        externalGroupId: String,
    ): List<GrtMembership>

    suspend fun createMembership(
        client: AuthenticatedSupabaseClient,
        ctx: ExecutionContext,
        externalGroupId: String,
        groupId: String,
        permission: String,
    ): GrtMembership

    /**
     * Fetch the membership, delete it, enqueue a RECONCILE_ASSET sync job,
     * and return true. Returns true even if the membership was not found
     * (idempotent delete).
     */
    suspend fun deleteMembership(
        client: AuthenticatedSupabaseClient,
        ctx: ExecutionContext,
        membershipId: String,
    ): Boolean

    // ── Shared resolver logic ─────────────────────────────────────────────────

    suspend fun requireEditorPermission(
        ctx: ExecutionContext,
        authService: ViaAccessAuthorizationService,
    ) = ctx.requireTenantPermission(authService, tenantName, TenantPermission.EDITOR)
}
