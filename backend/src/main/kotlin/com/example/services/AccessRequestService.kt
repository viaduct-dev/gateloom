package com.example.services

import com.example.AuthenticatedSupabaseClient
import org.slf4j.LoggerFactory

open class AccessRequestService {

    private val log = LoggerFactory.getLogger(AccessRequestService::class.java)

    open suspend fun submit(
        client: AuthenticatedSupabaseClient,
        tenantName: String,
        externalGroupId: String,
        groupId: String,
        requestedPermission: String,
        requestedBy: String,
    ): AccessRequestEntity {
        val entity = client.createAccessRequest(
            tenantName = tenantName,
            externalGroupId = externalGroupId,
            groupId = groupId,
            requestedPermission = requestedPermission,
            requestedBy = requestedBy,
        )
        client.insertAuditEvent(
            actorId = requestedBy,
            eventType = "ACCESS_REQUEST_CREATED",
            targetType = "AccessRequest",
            targetId = entity.id,
            after = """{"status":"PENDING","requested_permission":"$requestedPermission"}""",
        )
        return entity
    }

    open suspend fun approve(
        client: AuthenticatedSupabaseClient,
        requestId: String,
        reviewerId: String,
        note: String?,
    ): AccessRequestEntity {
        val request = client.getAccessRequestById(requestId)
            ?: error("Access request not found: $requestId")

        if (request.status != "PENDING" && request.status != "APPROVED") {
            error("Access request is not approvable (current status: ${request.status})")
        }

        val externalGroup = client.getExternalGroupById(request.external_group_id)
            ?: error("External group not found: ${request.external_group_id}")

        val supportedPermissions = when (externalGroup.group_type) {
            "GITHUB_TEAM" -> setOf("MEMBER", "MAINTAINER")
            "ASANA_PROJECT" -> setOf("COMMENTER", "EDITOR", "MANAGER")
            else -> emptySet()
        }
        if (request.requested_permission !in supportedPermissions) {
            error(
                "Access requests are not supported for ${externalGroup.group_type} " +
                    "permission ${request.requested_permission}"
            )
        }

        val updated = if (request.status == "PENDING") {
            client.transitionAccessRequestFromPending(
                id = requestId,
                status = "APPROVED",
                reviewedBy = reviewerId,
                reviewerNote = note,
            ) ?: error("Access request was already processed by another reviewer")
        } else {
            request
        }

        try {
            when (externalGroup.group_type) {
                "GITHUB_TEAM" -> client.upsertGitHubTeamMembership(
                    request.external_group_id,
                    request.group_id,
                    request.requested_permission,
                )
                "ASANA_PROJECT" -> client.upsertAsanaProjectMembership(
                    request.external_group_id,
                    request.group_id,
                    request.requested_permission,
                )
            }
            client.createSyncJob(
                request.external_group_id,
                externalGroup.group_type,
                externalGroup.tenant_name,
                "RECONCILE_ASSET",
            )
            if (request.status == "PENDING") {
                client.insertAuditEvent(
                    actorId = reviewerId,
                    eventType = "ACCESS_REQUEST_APPROVED",
                    targetType = "AccessRequest",
                    targetId = requestId,
                    after = """{"status":"APPROVED","reviewer_note":${note.jsonStringOrNull()}}""",
                )
            }
        } catch (e: Exception) {
            log.error(
                "Access request $requestId was APPROVED but side effects failed — " +
                    "re-call approveAccessRequest to retry. Error: ${e.message}"
            )
            throw e
        }

        return updated
    }

    open suspend fun reject(
        client: AuthenticatedSupabaseClient,
        requestId: String,
        reviewerId: String,
        note: String?,
    ): AccessRequestEntity {
        val request = client.getAccessRequestById(requestId)
            ?: error("Access request not found: $requestId")

        if (request.status != "PENDING") {
            error("Access request is not in PENDING state (current: ${request.status})")
        }

        val updated = client.transitionAccessRequestFromPending(
            id = requestId,
            status = "REJECTED",
            reviewedBy = reviewerId,
            reviewerNote = note,
        ) ?: error("Access request was already processed by another reviewer")

        client.insertAuditEvent(
            actorId = reviewerId,
            eventType = "ACCESS_REQUEST_REJECTED",
            targetType = "AccessRequest",
            targetId = requestId,
            after = """{"status":"REJECTED","reviewer_note":${note.jsonStringOrNull()}}""",
        )

        return updated
    }

    open suspend fun cancel(
        client: AuthenticatedSupabaseClient,
        requestId: String,
        actorId: String,
    ): AccessRequestEntity {
        val request = client.getAccessRequestById(requestId)
            ?: error("Access request not found: $requestId")

        if (request.status != "PENDING") {
            error("Access request is not in PENDING state (current: ${request.status})")
        }

        val updated = client.transitionAccessRequestFromPending(
            id = requestId,
            status = "CANCELED",
            reviewedBy = actorId,
        ) ?: error("Access request was already processed by another reviewer")

        client.insertAuditEvent(
            actorId = actorId,
            eventType = "ACCESS_REQUEST_CANCELED",
            targetType = "AccessRequest",
            targetId = requestId,
            after = """{"status":"CANCELED"}""",
        )

        return updated
    }
}

private fun String?.jsonStringOrNull(): String =
    this?.replace("\\", "\\\\")
        ?.replace("\"", "\\\"")
        ?.let { "\"$it\"" }
        ?: "null"
