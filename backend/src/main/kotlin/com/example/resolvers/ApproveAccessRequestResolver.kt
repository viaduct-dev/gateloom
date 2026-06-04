package com.example.resolvers

import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import org.slf4j.LoggerFactory
import viaduct.api.resolver.Resolver
import viaduct.api.grts.AccessRequest

@Resolver
class ApproveAccessRequestResolver(
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.ApproveAccessRequest() {
    private val log = LoggerFactory.getLogger(ApproveAccessRequestResolver::class.java)

    override suspend fun resolve(ctx: Context): AccessRequest {
        val requestId = ctx.arguments.id.internalID
        val note = ctx.arguments.note

        val request = ctx.authenticatedClient.getAccessRequestById(requestId)
            ?: error("Access request not found: $requestId")

        ctx.requireTenantPermission(authService, request.tenant_name, TenantPermission.EDITOR)

        // Allow replaying an already-APPROVED request so that a partial failure
        // (membership write or sync enqueue threw after the CAS committed) can be
        // retried without reverting the status.  Any other terminal status is a
        // hard error.
        if (request.status != "PENDING" && request.status != "APPROVED") {
            error("Access request is not approvable (current status: ${request.status})")
        }

        val externalGroup = ctx.authenticatedClient.getExternalGroupById(request.external_group_id)
            ?: error("External group not found: ${request.external_group_id}")

        // CAS: atomically move PENDING → APPROVED. Returns null if another reviewer
        // already won the race (or we are replaying an APPROVED request).
        val updated = if (request.status == "PENDING") {
            ctx.authenticatedClient.transitionAccessRequestFromPending(
                id = requestId,
                status = "APPROVED",
                reviewedBy = ctx.userId,
                reviewerNote = note,
            ) ?: error("Access request was already processed by another reviewer")
        } else {
            request  // replay: CAS already committed, re-run idempotent steps below
        }

        // These steps are all idempotent — safe to re-run if a previous attempt
        // completed the CAS but then failed mid-way.
        try {
            when (externalGroup.group_type) {
                "GITHUB_TEAM"   -> ctx.authenticatedClient.upsertGitHubTeamMembership(request.external_group_id, request.group_id, request.requested_permission)
                "ASANA_PROJECT" -> ctx.authenticatedClient.upsertAsanaProjectMembership(request.external_group_id, request.group_id, request.requested_permission)
                else -> error("Unsupported group type: ${externalGroup.group_type}")
            }

            ctx.authenticatedClient.createSyncJob(request.external_group_id, externalGroup.group_type, externalGroup.tenant_name, "RECONCILE_ASSET")

            ctx.authenticatedClient.insertAuditEvent(
                actorId = ctx.userId,
                eventType = "ACCESS_REQUEST_APPROVED",
                targetType = "AccessRequest",
                targetId = requestId,
                after = """{"status":"APPROVED","reviewer_note":${if (note != null) "\"$note\"" else "null"}}""",
            )
        } catch (e: Exception) {
            log.error(
                "Access request $requestId was APPROVED but side effects failed — re-call approveAccessRequest to retry. Error: ${e.message}"
            )
            throw e
        }

        return updated.toGrt(ctx)
    }
}
