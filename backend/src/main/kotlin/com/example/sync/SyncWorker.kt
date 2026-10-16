package com.example.sync

import com.example.captureException
import com.example.SupabaseService
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory

private val log = LoggerFactory.getLogger("SyncWorker")
private const val POLL_INTERVAL_MS = 5_000L
private const val STALE_RECOVERY_EVERY_N_POLLS = 12  // ~60s

/**
 * Background coroutine that polls sync_jobs for PENDING work and dispatches it.
 *
 * All resolvers that mutate group membership enqueue RECONCILE_ASSET jobs but do
 * not execute them inline (except SyncAssetResolver, which fires an inline
 * coroutine for explicit user-triggered syncs). This worker closes that gap by
 * continuously draining the queue, which is how ArchiveGroup, AddGroupMember,
 * RemoveGroupMember, membership deletes, and approval side-effects get executed.
 */
fun startSyncWorker(
    supabaseService: SupabaseService,
    httpClient: HttpClient,
    githubSyncExecutor: GitHubSyncExecutor?,
    discordSyncExecutor: DiscordSyncExecutor? = null,
    googleSyncExecutor: GoogleSyncExecutor? = null,
    googleGroupSyncExecutor: GoogleGroupSyncExecutor = GoogleGroupSyncExecutor.fromEnv(),
) {
    val serviceClient = supabaseService.createServiceClient(httpClient) ?: run {
        log.warn("SyncWorker: SUPABASE_SERVICE_ROLE_KEY not set or equals anon key, not starting")
        return
    }
    CoroutineScope(Dispatchers.IO).launch {
        log.info("SyncWorker started (poll interval ${POLL_INTERVAL_MS}ms)")
        var pollCount = 0
        while (true) {
            try {
                drainOnce(serviceClient, githubSyncExecutor, discordSyncExecutor, googleSyncExecutor, googleGroupSyncExecutor)
                if (++pollCount % STALE_RECOVERY_EVERY_N_POLLS == 0) {
                    if (!googleGroupSyncExecutor.simulation) recoverStalePendingRoleMemberships(serviceClient)
                }
            } catch (e: Exception) {
                log.error("SyncWorker poll error: ${e.message}", e)
            }
            delay(POLL_INTERVAL_MS)
        }
    }
}

private suspend fun recoverStalePendingRoleMemberships(
    serviceClient: com.example.AuthenticatedSupabaseClient,
) {
    try {
        val serverIds = serviceClient.getServerIdsWithStalePendingRoleMemberships()
        for (serverId in serverIds) {
            if (!serviceClient.hasPendingReconcileJobsForExternalGroup(serverId)) {
                val eg = serviceClient.getExternalGroupById(serverId) ?: continue
                serviceClient.createSyncJob(eg.id, eg.group_type, eg.tenant_name, "RECONCILE_ASSET")
                log.info("SyncWorker: re-enqueued stale reconcile for Discord server $serverId")
            }
        }
    } catch (e: Exception) {
        log.warn("SyncWorker: stale recovery pass failed: ${e.message}")
    }
}

private suspend fun drainOnce(
    serviceClient: com.example.AuthenticatedSupabaseClient,
    githubSyncExecutor: GitHubSyncExecutor?,
    discordSyncExecutor: DiscordSyncExecutor? = null,
    googleSyncExecutor: GoogleSyncExecutor? = null,
    googleGroupSyncExecutor: GoogleGroupSyncExecutor = GoogleGroupSyncExecutor.fromEnv(),
) {
    // Local Google simulation must leave other providers' queued work untouched.
    val job = serviceClient.claimNextSyncJob(if (googleGroupSyncExecutor.simulation) "GOOGLE_GROUP" else null) ?: return

    log.info("SyncWorker claimed job ${job.id} (${job.action}, external_group ${job.external_group_id}, type ${job.group_type}, attempt ${job.attempt_count})")

    try {

    when (job.group_type) {
        "GITHUB_TEAM" -> {
            if (githubSyncExecutor == null) {
                serviceClient.updateSyncJob(job.id, "ABANDONED", lastError = "GitHub sync executor not configured")
                return
            }
            val teamPair = serviceClient.getGitHubTeamGroups().firstOrNull { it.first.id == job.external_group_id }
            if (teamPair == null) {
                serviceClient.updateSyncJob(job.id, "ABANDONED", lastError = "External group not found")
                return
            }
            val (_, team) = teamPair
            val preview = job.action == "PREVIEW_ASSET"
            githubSyncExecutor.executeTeamSync(serviceClient, job, team.slug, preview)
        }
        "GITHUB_ORG" -> {
            if (githubSyncExecutor == null) {
                serviceClient.updateSyncJob(job.id, "ABANDONED", lastError = "GitHub sync executor not configured")
                return
            }
            val orgPair = serviceClient.getGitHubOrgGroups().firstOrNull { it.first.id == job.external_group_id }
            if (orgPair == null) {
                serviceClient.updateSyncJob(job.id, "ABANDONED", lastError = "External group not found")
                return
            }
            val (_, org) = orgPair
            val preview = job.action == "PREVIEW_ASSET"
            githubSyncExecutor.executeOrgSync(serviceClient, job, org.org, preview)
        }
        "ASANA_PROJECT" -> {
            // Asana sync execution is not yet implemented. Jobs are abandoned so they
            // don't block queue draining. A future AsanaSyncExecutor will handle these.
            log.info("SyncWorker: Asana sync not yet implemented, abandoning job ${job.id} (${job.group_type})")
            serviceClient.updateSyncJob(job.id, "ABANDONED", lastError = "Asana sync executor not yet implemented")
        }
        "DISCORD_ORG" -> {
            if (discordSyncExecutor == null) {
                serviceClient.updateSyncJob(job.id, "ABANDONED", lastError = "Discord sync executor not configured (DISCORD_BOT_TOKEN missing)")
                return
            }
            val serverPair = serviceClient.getDiscordOrgGroups().firstOrNull { it.first.id == job.external_group_id }
            if (serverPair == null) {
                serviceClient.updateSyncJob(job.id, "ABANDONED", lastError = "External group not found")
                return
            }
            val (_, server) = serverPair
            discordSyncExecutor.executeServerSync(serviceClient, job, server.guild_id)
        }
        "GOOGLE_GROUP" -> {
            val target = serviceClient.getGoogleGroups().firstOrNull { it.first.id == job.external_group_id }?.second
            if (target == null) {
                serviceClient.updateSyncJob(job.id, "ABANDONED", lastError = "Google Group not found")
                return
            }
            googleGroupSyncExecutor.execute(serviceClient, job, target)
        }
        "GOOGLE_ORG" -> {
            if (googleSyncExecutor == null) {
                serviceClient.updateSyncJob(job.id, "ABANDONED", lastError = "Google sync executor not configured (GOOGLE_DOMAINS missing)")
                return
            }
            val workspacePair = serviceClient.getGoogleOrgGroups().firstOrNull { it.first.id == job.external_group_id }
            if (workspacePair == null) {
                serviceClient.updateSyncJob(job.id, "ABANDONED", lastError = "External group not found")
                return
            }
            val (_, workspace) = workspacePair
            googleSyncExecutor.executeWorkspaceSync(serviceClient, job, workspace.domain)
        }
        else -> {
            log.warn("SyncWorker: unknown group type ${job.group_type}, abandoning job ${job.id}")
            serviceClient.updateSyncJob(job.id, "ABANDONED", lastError = "Unknown group type: ${job.group_type}")
        }
    }
    } catch (e: Exception) {
        // Safety net: executor crashed without updating the job — mark FAILED so it doesn't stay RUNNING
        log.error("SyncWorker: uncaught exception for job ${job.id}, marking FAILED", e)
        captureException {
            serviceClient.updateSyncJob(job.id, "FAILED", lastError = "Unexpected error: ${e.message?.take(500)}", attemptCount = job.attempt_count + 1)
        }
    }
}
