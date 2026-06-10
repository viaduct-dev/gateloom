package com.example.sync

import com.pulumi.automation.ConfigValue
import com.pulumi.automation.LocalWorkspace
import com.pulumi.automation.LocalWorkspaceOptions
import com.pulumi.automation.PreviewOptions
import com.pulumi.automation.RefreshOptions
import com.pulumi.automation.UpOptions
import com.example.AuthenticatedSupabaseClient
import com.example.services.SyncJobEntity
import org.slf4j.LoggerFactory
import java.time.Instant
import java.time.temporal.ChronoUnit

private const val MAX_ATTEMPTS = 3

class GitHubSyncExecutor(
    private val githubToken: String,
    private val githubOrg: String,
) {
    private val log = LoggerFactory.getLogger(GitHubSyncExecutor::class.java)

    suspend fun executeTeamSync(
        client: AuthenticatedSupabaseClient,
        job: SyncJobEntity,
        teamSlug: String,
        preview: Boolean = false,
    ) {
        val newAttempt = job.attempt_count + 1
        log.info("executeTeamSync starting job=${job.id} team=$teamSlug attempt=$newAttempt PATH=${System.getenv("PATH")}")
        client.updateSyncJob(job.id, "RUNNING", attemptCount = newAttempt)
        try {
            val db: StackDb = if (job.action == "CLEAR_ASSET") EmptyStackDb else SupabaseStackDb(client, groupType = "GITHUB_TEAM")

            if (job.action != "CLEAR_ASSET") {
                val policies = db.loadPoliciesForAsset(job.external_group_id)
                val missingIdentities = mutableListOf<String>()
                for (policy in policies) {
                    for (member in db.loadMembersForGroup(policy.groupId)) {
                        if (db.loadExternalIdentity(member.personId, "github") == null) {
                            missingIdentities += member.personId
                        }
                    }
                }
                if (missingIdentities.isNotEmpty()) {
                    val personIds = missingIdentities.distinct()
                    val persons = client.getPersonsByIds(personIds).associateBy { it.id }
                    val names = personIds.map { id ->
                        persons[id]?.let { it.display_name ?: it.email ?: id } ?: id
                    }
                    val msg = "Missing or unverified GitHub identities for: ${names.joinToString()}"
                    log.warn("Sync job ${job.id} BLOCKED: $msg")
                    client.updateSyncJob(job.id, "BLOCKED", lastError = msg)
                    client.updateMembershipSyncStatus(job.external_group_id, "DEGRADED")
                    return
                }
            }

            val stackName = "viaaccess-team-${job.external_group_id}"

            val stack = LocalWorkspace.createOrSelectStack(
                "viaaccess-github",
                stackName,
                githubTeamStackProgram(teamSlug, job.external_group_id, db),
                localWorkspaceOptions()
            )

            stack.setConfig("github:token", ConfigValue(githubToken, true))
            stack.setConfig("github:owner", ConfigValue(githubOrg))

            when {
                job.action == "IMPORT_ASSET" -> {
                    val result = stack.refresh(RefreshOptions.builder()
                        .onStandardOutput { log.info("[import] $it") }
                        .build())
                    val changes = result.summary()?.resourceChanges()
                    val summary = if (changes.isNullOrEmpty()) "no changes"
                        else changes.entries.joinToString(", ") { "${it.key}: ${it.value}" }
                    log.info("Import job ${job.id} succeeded: $summary")
                    client.updateSyncJob(job.id, "SUCCEEDED", planSummary = summary, attemptCount = newAttempt)
                    client.updateMembershipSyncStatus(job.external_group_id, "HEALTHY")
                }
                job.action == "CLEAR_ASSET" || preview -> {
                    if (job.action == "CLEAR_ASSET") {
                        val result = stack.up(UpOptions.builder()
                            .onStandardOutput { log.info("[clear] $it") }
                            .build())
                        val changes = result.summary()?.resourceChanges()
                        val summary = if (changes.isNullOrEmpty()) "no changes"
                            else changes.entries.joinToString(", ") { "${it.key}: ${it.value}" }
                        log.info("Clear job ${job.id} succeeded: $summary")
                        client.updateSyncJob(job.id, "SUCCEEDED", planSummary = summary, attemptCount = newAttempt)
                        client.updateMembershipSyncStatus(job.external_group_id, "HEALTHY")
                    } else {
                        val result = stack.preview(PreviewOptions.builder()
                            .onStandardOutput { log.info("[preview] $it") }
                            .build())
                        val changes = result.changeSummary()
                        val summary = if (changes.isNullOrEmpty()) "no changes"
                            else changes.entries.joinToString(", ") { "${it.key}: ${it.value}" }
                        client.updateSyncJob(job.id, "SUCCEEDED", planSummary = summary, attemptCount = newAttempt)
                    }
                }
                else -> {
                    val result = stack.up(UpOptions.builder()
                        .onStandardOutput { log.info("[up] $it") }
                        .build())
                    val changes = result.summary()?.resourceChanges()
                    val summary = if (changes.isNullOrEmpty()) "no changes"
                        else changes.entries.joinToString(", ") { "${it.key}: ${it.value}" }
                    log.info("Sync job ${job.id} succeeded: $summary")
                    client.updateSyncJob(job.id, "SUCCEEDED", planSummary = summary, attemptCount = newAttempt)
                    client.updateMembershipSyncStatus(job.external_group_id, "HEALTHY")
                    maybeArchiveDeletingGroups(client, job.external_group_id)
                }
            }
        } catch (e: Exception) {
            log.error("Sync job ${job.id} failed (attempt $newAttempt)", e)
            if (newAttempt >= MAX_ATTEMPTS) {
                log.warn("Sync job ${job.id} EXHAUSTED after $newAttempt attempts")
                client.updateSyncJob(job.id, "EXHAUSTED", lastError = e.message?.take(2000), attemptCount = newAttempt)
                client.updateMembershipSyncStatus(job.external_group_id, "FAILED")
                maybeArchiveDeletingGroups(client, job.external_group_id)
            } else {
                val retryAt = Instant.now().plus((newAttempt * 5).toLong(), ChronoUnit.MINUTES).toString()
                client.updateSyncJob(job.id, "FAILED", lastError = e.message?.take(2000), attemptCount = newAttempt, nextRetryAt = retryAt)
                client.updateMembershipSyncStatus(job.external_group_id, "DEGRADED")
            }
        }
    }

    suspend fun executeOrgSync(
        client: AuthenticatedSupabaseClient,
        job: SyncJobEntity,
        org: String,
        preview: Boolean = false,
    ) {
        val newAttempt = job.attempt_count + 1
        client.updateSyncJob(job.id, "RUNNING", attemptCount = newAttempt)
        try {
            val db: StackDb = if (job.action == "CLEAR_ASSET") EmptyStackDb else SupabaseStackDb(client, groupType = "GITHUB_ORG")

            val stackName = "viaaccess-org-${job.external_group_id}"

            val stack = LocalWorkspace.createOrSelectStack(
                "viaaccess-github",
                stackName,
                githubOrgStackProgram(org, job.external_group_id, db),
                localWorkspaceOptions()
            )

            stack.setConfig("github:token", ConfigValue(githubToken, true))
            stack.setConfig("github:owner", ConfigValue(githubOrg))

            when {
                job.action == "IMPORT_ASSET" -> {
                    val result = stack.refresh(RefreshOptions.builder()
                        .onStandardOutput { log.info("[import] $it") }
                        .build())
                    val changes = result.summary()?.resourceChanges()
                    val summary = if (changes.isNullOrEmpty()) "no changes"
                        else changes.entries.joinToString(", ") { "${it.key}: ${it.value}" }
                    client.updateSyncJob(job.id, "SUCCEEDED", planSummary = summary, attemptCount = newAttempt)
                    client.updateMembershipSyncStatus(job.external_group_id, "HEALTHY")
                }
                job.action == "CLEAR_ASSET" -> {
                    val result = stack.up(UpOptions.builder()
                        .onStandardOutput { log.info("[clear] $it") }
                        .build())
                    val changes = result.summary()?.resourceChanges()
                    val summary = if (changes.isNullOrEmpty()) "no changes"
                        else changes.entries.joinToString(", ") { "${it.key}: ${it.value}" }
                    log.info("Clear job ${job.id} succeeded: $summary")
                    client.updateSyncJob(job.id, "SUCCEEDED", planSummary = summary, attemptCount = newAttempt)
                    client.updateMembershipSyncStatus(job.external_group_id, "HEALTHY")
                }
                preview -> {
                    val result = stack.preview(PreviewOptions.builder()
                        .onStandardOutput { log.info("[preview] $it") }
                        .build())
                    val changes = result.changeSummary()
                    val summary = if (changes.isNullOrEmpty()) "no changes"
                        else changes.entries.joinToString(", ") { "${it.key}: ${it.value}" }
                    client.updateSyncJob(job.id, "SUCCEEDED", planSummary = summary, attemptCount = newAttempt)
                }
                else -> {
                    val result = stack.up(UpOptions.builder()
                        .onStandardOutput { log.info("[up] $it") }
                        .build())
                    val changes = result.summary()?.resourceChanges()
                    val summary = if (changes.isNullOrEmpty()) "no changes"
                        else changes.entries.joinToString(", ") { "${it.key}: ${it.value}" }
                    client.updateSyncJob(job.id, "SUCCEEDED", planSummary = summary, attemptCount = newAttempt)
                    client.updateMembershipSyncStatus(job.external_group_id, "HEALTHY")
                    maybeArchiveDeletingGroups(client, job.external_group_id)
                }
            }
        } catch (e: Exception) {
            log.error("Sync job ${job.id} failed (attempt $newAttempt)", e)
            if (newAttempt >= MAX_ATTEMPTS) {
                client.updateSyncJob(job.id, "EXHAUSTED", lastError = e.message?.take(2000), attemptCount = newAttempt)
                client.updateMembershipSyncStatus(job.external_group_id, "FAILED")
                maybeArchiveDeletingGroups(client, job.external_group_id)
            } else {
                val retryAt = Instant.now().plus((newAttempt * 5).toLong(), ChronoUnit.MINUTES).toString()
                client.updateSyncJob(job.id, "FAILED", lastError = e.message?.take(2000), attemptCount = newAttempt, nextRetryAt = retryAt)
                client.updateMembershipSyncStatus(job.external_group_id, "DEGRADED")
            }
        }
    }

    private suspend fun maybeArchiveDeletingGroups(
        client: AuthenticatedSupabaseClient,
        assetId: String,
    ) {
        // For each DELETING group with a policy on this asset, check if all assets
        // affected by that group have finished reconciling. If so, mark ARCHIVED.
        val groupIds = client.getGroupIdsWithMembershipsOnExternalGroup(assetId)
        for (groupId in groupIds) {
            val group = client.getGroupById(groupId) ?: continue
            if (group.status != "DELETING") continue
            val allAffected = client.getExternalGroupsAffectedByGroup(groupId)
            val hasPending = allAffected.any { client.hasPendingReconcileJobsForExternalGroup(it.assetId) }
            if (!hasPending) {
                log.info("Group $groupId DELETING → ARCHIVED (all reconcile jobs complete)")
                client.updateGroupStatus(groupId, "ARCHIVED")
            }
        }
    }

    companion object {
        fun fromEnv(): GitHubSyncExecutor? {
            val token = System.getenv("GITHUB_TOKEN") ?: return null
            // Support GITHUB_ORGS (comma-separated) with fallback to GITHUB_ORG
            val orgsEnv = System.getenv("GITHUB_ORGS")
            val org = if (!orgsEnv.isNullOrBlank()) {
                orgsEnv.split(",").map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return null
            } else {
                System.getenv("GITHUB_ORG") ?: return null
            }
            return GitHubSyncExecutor(token, org)
        }

        /**
         * Env vars that configure Pulumi to use local filesystem state.
         * PULUMI_BACKEND_URL=file://~ uses ~/.pulumi/stacks.
         * PULUMI_CONFIG_PASSPHRASE="" disables the secrets encryption prompt.
         * Can be overridden via env vars for production (e.g. Supabase Storage backend).
         */
        fun localWorkspaceOptions(): LocalWorkspaceOptions =
            LocalWorkspaceOptions.builder()
                .environmentVariables(mapOf(
                    "PULUMI_BACKEND_URL" to (System.getenv("PULUMI_BACKEND_URL") ?: "file://~"),
                    "PULUMI_CONFIG_PASSPHRASE" to (System.getenv("PULUMI_CONFIG_PASSPHRASE") ?: ""),
                ))
                .build()
    }
}
