package com.example.resolvers

import com.example.services.AccessRequestEntity
import viaduct.api.grts.AccessRequest
import viaduct.api.grts.AccessRequestStatus

internal fun AccessRequestEntity.toGrt(ctx: viaduct.api.context.ExecutionContext): AccessRequest =
    AccessRequest.Builder(ctx)
        .id(ctx.globalIDFor(AccessRequest.Reflection, id))
        .tenantName(tenant_name)
        .requestedPermission(requested_permission)
        .status(AccessRequestStatus.valueOf(status))
        .requestedBy(requested_by)
        .reviewedBy(reviewed_by)
        .requestedAt(requested_at.toGraphQLInstant())
        .reviewedAt(reviewed_at.toGraphQLInstantOrNull())
        .reviewerNote(reviewer_note)
        .build()

internal fun availablePermissionsFor(groupType: String): List<String> = when (groupType) {
    "GITHUB_TEAM"   -> listOf("MEMBER", "MAINTAINER")
    "GITHUB_ORG"    -> listOf("MEMBER")
    "ASANA_PROJECT" -> listOf("COMMENTER", "EDITOR", "MANAGER")
    else            -> listOf("MEMBER")
}
