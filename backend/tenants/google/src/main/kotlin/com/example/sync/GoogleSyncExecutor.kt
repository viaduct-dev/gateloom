package com.example.sync

import com.example.captureException
import com.example.AuthenticatedSupabaseClient
import com.example.services.SyncJobEntity
import org.slf4j.LoggerFactory
import java.time.Instant
import java.time.temporal.ChronoUnit

private const val GOOGLE_MAX_ATTEMPTS = 3

class GoogleSyncExecutor(
    private val googleClients: List<GoogleWorkspaceClient>,
) {
    private val log = LoggerFactory.getLogger(GoogleSyncExecutor::class.java)

    suspend fun executeWorkspaceSync(
        client: AuthenticatedSupabaseClient,
        job: SyncJobEntity,
        domain: String,
    ) {
        val newAttempt = job.attempt_count + 1
        client.updateSyncJob(job.id, "RUNNING", attemptCount = newAttempt)
        try {
            val googleClient = googleClients.firstOrNull { it.domain == domain }

            when (job.action) {
                "CLEAR_ASSET" -> {
                    if (googleClient == null) {
                        val msg = "No Google Workspace client configured for domain $domain"
                        log.warn(msg)
                        client.updateSyncJob(job.id, "ABANDONED", lastError = msg, attemptCount = newAttempt)
                        return
                    }
                    // Suspend all ViaAccess-provisioned members
                    val memberships = client.getGoogleOrgMembershipsByGroup(job.external_group_id)
                    var suspended = 0
                    for (membership in memberships) {
                        val members = client.getGroupMembersForGroups(listOf(membership.group_id))
                        for (m in members) {
                            val person = client.getPersonById(m.person_id)
                            val email = person?.email
                            if (email != null && email.endsWith("@$domain")) {
                                captureException { googleClient.suspendUser(email) }
                                suspended++
                            }
                        }
                    }
                    val summary = "Suspended $suspended user(s) in domain $domain"
                    log.info("Google CLEAR job ${job.id}: $summary")
                    client.updateSyncJob(job.id, "SUCCEEDED", planSummary = summary, attemptCount = newAttempt)
                    client.updateGoogleMembershipSyncStatus(job.external_group_id, "HEALTHY")
                }
                else -> {
                    // RECONCILE: verify members exist in the workspace
                    if (googleClient == null) {
                        val msg = "No Google Workspace client configured for domain $domain — marking PENDING"
                        log.info(msg)
                        client.updateSyncJob(job.id, "SUCCEEDED", planSummary = msg, attemptCount = newAttempt)
                        client.updateGoogleMembershipSyncStatus(job.external_group_id, "PENDING")
                        return
                    }

                    val workspaceUsers = googleClient.listUsers()
                    val userEmails = workspaceUsers.map { it.primaryEmail }.toSet()

                    val memberships = client.getGoogleOrgMembershipsByGroup(job.external_group_id)
                    var healthy = 0
                    val notFound = mutableListOf<String>()

                    for (membership in memberships) {
                        val members = client.getGroupMembersForGroups(listOf(membership.group_id))
                        for (m in members) {
                            val person = client.getPersonById(m.person_id)
                            val email = person?.email
                            if (email != null && email in userEmails) {
                                healthy++
                            } else if (email != null) {
                                notFound += email
                            }
                        }
                    }

                    val summary = buildString {
                        append("$healthy member(s) verified in workspace $domain")
                        if (notFound.isNotEmpty()) {
                            append("; not found in workspace: ${notFound.joinToString()}")
                        }
                    }
                    log.info("Google RECONCILE job ${job.id}: $summary")
                    client.updateSyncJob(job.id, "SUCCEEDED", planSummary = summary, attemptCount = newAttempt)
                    val status = if (notFound.isEmpty()) "HEALTHY" else "PENDING"
                    client.updateGoogleMembershipSyncStatus(job.external_group_id, status)
                }
            }
        } catch (e: Exception) {
            log.error("Google sync job ${job.id} failed (attempt $newAttempt)", e)
            if (newAttempt >= GOOGLE_MAX_ATTEMPTS) {
                client.updateSyncJob(job.id, "EXHAUSTED", lastError = e.message?.take(2000), attemptCount = newAttempt)
                client.updateGoogleMembershipSyncStatus(job.external_group_id, "FAILED")
            } else {
                val retryAt = Instant.now().plus((newAttempt * 5).toLong(), ChronoUnit.MINUTES).toString()
                client.updateSyncJob(job.id, "FAILED", lastError = e.message?.take(2000), attemptCount = newAttempt, nextRetryAt = retryAt)
                client.updateGoogleMembershipSyncStatus(job.external_group_id, "DEGRADED")
            }
        }
    }
}
