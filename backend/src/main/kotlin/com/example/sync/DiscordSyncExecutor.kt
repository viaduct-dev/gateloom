package com.example.sync

import com.example.AuthenticatedSupabaseClient
import com.example.services.SyncJobEntity
import org.slf4j.LoggerFactory
import java.time.Instant
import java.time.temporal.ChronoUnit

private const val DISCORD_MAX_ATTEMPTS = 3

class DiscordSyncExecutor(
    private val discordClient: DiscordClient,
) {
    private val log = LoggerFactory.getLogger(DiscordSyncExecutor::class.java)

    suspend fun executeServerSync(
        client: AuthenticatedSupabaseClient,
        job: SyncJobEntity,
        guildId: String,
    ) {
        val newAttempt = job.attempt_count + 1
        client.updateSyncJob(job.id, "RUNNING", attemptCount = newAttempt)
        try {
            when (job.action) {
                "CLEAR_ASSET" -> {
                    // Kick all ViaAccess-provisioned members from the guild
                    val memberships = client.getDiscordOrgMembershipsByGroup(job.external_group_id)
                    var kicked = 0
                    for (membership in memberships) {
                        val members = client.getGroupMembersForGroups(listOf(membership.group_id))
                        for (m in members) {
                            val identities = client.getExternalIdentitiesForPerson(m.person_id)
                            val discordId = identities.firstOrNull { it.provider == "discord" }?.external_user_id
                            if (discordId != null) {
                                runCatching { discordClient.kickMember(guildId, discordId) }
                                kicked++
                            }
                        }
                    }
                    val summary = "Kicked $kicked member(s) from guild $guildId"
                    log.info("Discord CLEAR job ${job.id} complete: $summary")
                    client.updateSyncJob(job.id, "SUCCEEDED", planSummary = summary, attemptCount = newAttempt)
                    client.updateDiscordMembershipSyncStatus(job.external_group_id, "HEALTHY")
                }
                else -> {
                    // RECONCILE_ASSET or similar: check who's in the guild
                    val guildMembers = discordClient.listGuildMembers(guildId)
                    val guildMemberIds = guildMembers.mapNotNull { it.user?.id }.toSet()

                    val memberships = client.getDiscordOrgMembershipsByGroup(job.external_group_id)
                    val missingInvites = mutableListOf<String>()
                    var healthy = 0

                    for (membership in memberships) {
                        val members = client.getGroupMembersForGroups(listOf(membership.group_id))
                        for (m in members) {
                            val identities = client.getExternalIdentitiesForPerson(m.person_id)
                            val discordId = identities.firstOrNull { it.provider == "discord" }?.external_user_id
                            if (discordId != null && guildMemberIds.contains(discordId)) {
                                healthy++
                            } else if (discordId != null) {
                                // Not in guild — generate invite
                                val invite = runCatching { discordClient.createInvite(guildId) }.getOrNull()
                                if (invite?.url != null) missingInvites += invite.url!!
                            }
                        }
                    }

                    val summary = buildString {
                        append("$healthy member(s) already in guild")
                        if (missingInvites.isNotEmpty()) {
                            append("; ${missingInvites.size} invite(s) generated: ${missingInvites.joinToString()}")
                        }
                    }
                    log.info("Discord RECONCILE job ${job.id} complete: $summary")
                    client.updateSyncJob(job.id, "SUCCEEDED", planSummary = summary, attemptCount = newAttempt)
                    client.updateDiscordMembershipSyncStatus(job.external_group_id, "HEALTHY")
                }
            }
        } catch (e: Exception) {
            log.error("Discord sync job ${job.id} failed (attempt $newAttempt)", e)
            if (newAttempt >= DISCORD_MAX_ATTEMPTS) {
                client.updateSyncJob(job.id, "EXHAUSTED", lastError = e.message?.take(2000), attemptCount = newAttempt)
                client.updateDiscordMembershipSyncStatus(job.external_group_id, "FAILED")
            } else {
                val retryAt = Instant.now().plus((newAttempt * 5).toLong(), ChronoUnit.MINUTES).toString()
                client.updateSyncJob(job.id, "FAILED", lastError = e.message?.take(2000), attemptCount = newAttempt, nextRetryAt = retryAt)
                client.updateDiscordMembershipSyncStatus(job.external_group_id, "DEGRADED")
            }
        }
    }
}
