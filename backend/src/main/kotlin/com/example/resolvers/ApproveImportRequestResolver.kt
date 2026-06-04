package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.GroupService
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import viaduct.api.grts.ImportRequest
import viaduct.api.resolver.Resolver

@Resolver
class ApproveImportRequestResolver(
    private val authService: ViaAccessAuthorizationService,
    private val viaAccessService: ViaAccessService,
    private val groupService: GroupService,
) : MutationResolvers.ApproveImportRequest() {
    override suspend fun resolve(ctx: Context): ImportRequest {
        val id = ctx.arguments.id.internalID
        val note = ctx.arguments.note

        val req = ctx.authenticatedClient.getPendingImportRequests("github")
            .firstOrNull { it.id == id }
            ?: error("Import request not found or not PENDING: $id")

        ctx.requireTenantPermission(authService, req.tenant_name, TenantPermission.EDITOR)

        // Register GitHub team group
        val (group, _) = viaAccessService.createGitHubTeamGroup(
            ctx.authenticatedClient, req.org, req.team_slug, req.team_name
        )

        // Create ViaAccess group
        val viaGroup = groupService.createGroup(ctx.authenticatedClient, req.group_name, null, ctx.userId)

        // Ensure membership row so getExternalGroupsAffectedByGroup can find this relationship
        viaAccessService.upsertGitHubTeamMembership(ctx.authenticatedClient, group.id, viaGroup.id, "MEMBER")

        val updated = ctx.authenticatedClient.updateImportRequest(
            id = id,
            status = "APPROVED",
            reviewedBy = ctx.userId,
            reviewerNote = note,
            resultGroupId = viaGroup.id,
            resultImported = 0,
            resultAlreadyMember = 0,
        ) ?: error("CAS conflict: import request was already reviewed")

        return updated.toGrt(ctx)
    }
}
