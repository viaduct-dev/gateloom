package com.example.services

import com.example.AuthenticatedSupabaseClient

open class ImportRequestService(
    private val viaAccessService: ViaAccessService,
    private val groupService: GroupService,
) {

    open suspend fun submit(
        client: AuthenticatedSupabaseClient,
        tenantName: String,
        teamSlug: String,
        teamName: String,
        org: String,
        groupName: String,
        requestedBy: String,
    ): ImportRequestEntity = client.createImportRequest(
        tenantName = tenantName,
        teamSlug = teamSlug,
        teamName = teamName,
        org = org,
        groupName = groupName,
        requestedBy = requestedBy,
    )

    open suspend fun approve(
        client: AuthenticatedSupabaseClient,
        requestId: String,
        reviewerId: String,
        note: String?,
    ): ImportRequestEntity {
        val req = client.getPendingImportRequests("github")
            .firstOrNull { it.id == requestId }
            ?: error("Import request not found or not PENDING: $requestId")

        val (group, _) = viaAccessService.createGitHubTeamGroup(client, req.org, req.team_slug, req.team_name)
        val viaGroup = groupService.createGroup(client, req.group_name, null, reviewerId)
        viaAccessService.upsertGitHubTeamMembership(client, group.id, viaGroup.id, "MEMBER")

        return client.updateImportRequest(
            id = requestId,
            status = "APPROVED",
            reviewedBy = reviewerId,
            reviewerNote = note,
            resultGroupId = viaGroup.id,
            resultImported = 0,
            resultAlreadyMember = 0,
        ) ?: error("CAS conflict: import request was already reviewed")
    }

    open suspend fun reject(
        client: AuthenticatedSupabaseClient,
        requestId: String,
        reviewerId: String,
        note: String?,
    ): ImportRequestEntity {
        client.getPendingImportRequests("github")
            .firstOrNull { it.id == requestId }
            ?: error("Import request not found or not PENDING: $requestId")

        return client.updateImportRequest(
            id = requestId,
            status = "REJECTED",
            reviewedBy = reviewerId,
            reviewerNote = note,
        ) ?: error("CAS conflict: import request was already reviewed")
    }
}
