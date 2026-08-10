package com.example.resolvers

import com.example.services.ImportRequestEntity
import viaduct.api.grts.ImportRequest
import viaduct.api.grts.ImportRequestStatus

internal fun ImportRequestEntity.toGrt(ctx: viaduct.api.context.ExecutionContext): ImportRequest =
    ImportRequest.Builder(ctx)
        .id(ctx.globalIDFor(ImportRequest.Reflection, id))
        .tenantName(tenant_name)
        .teamSlug(team_slug)
        .teamName(team_name)
        .org(org)
        .groupName(group_name)
        .status(ImportRequestStatus.valueOf(status))
        .requestedBy(requested_by)
        .reviewedBy(reviewed_by)
        .requestedAt(requested_at.toGraphQLInstant())
        .reviewedAt(reviewed_at.toGraphQLInstantOrNull())
        .reviewerNote(reviewer_note)
        .resultImported(result_imported)
        .resultAlreadyMember(result_already_member)
        .build()
