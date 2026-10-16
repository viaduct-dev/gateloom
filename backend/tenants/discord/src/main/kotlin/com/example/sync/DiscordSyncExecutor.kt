package com.example.sync

import com.example.captureException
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
                                captureException { discordClient.kickMember(guildId, discordId) }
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
                    // RECONCILE_ASSET: ensure guild membership and role assignments are correct
                    val guildMembers = discordClient.listGuildMembers(guildId)
                    // Index by both snowflake ID and username so external_identities
                    // stored as either form can match guild members.
                    val guildMembersByDiscordId = guildMembers
                        .filter { it.user != null }
                        .associateBy { it.user!!.id }
                    val guildMembersByUsername = guildMembers
                        .filter { it.user != null }
                        .associateBy { it.user!!.username }

                    // ── Server membership reconcile ──────────────────────────
                    val memberships = client.getDiscordOrgMembershipsByGroup(job.external_group_id)
                    val missingInvites = mutableListOf<String>()
                    var healthy = 0

                    for (membership in memberships) {
                        val members = client.getGroupMembersForGroups(listOf(membership.group_id))
                        for (m in members) {
                            val identities = client.getExternalIdentitiesForPerson(m.person_id)
                            val discordId = identities.firstOrNull { it.provider == "discord" }?.external_user_id
                            if (discordId != null && (guildMembersByDiscordId.containsKey(discordId) || guildMembersByUsername.containsKey(discordId))) {
                                healthy++
                            } else if (discordId != null) {
                                val invite = captureException { discordClient.createInvite(guildId) }.getOrNull()
                                if (invite?.url != null) missingInvites += invite.url!!
                            }
                        }
                    }

                    // ── Role assignment reconcile ────────────────────────────
                    val serverRoles = client.getDiscordServerRoleGroupsByServer(job.external_group_id)
                    var rolesAssigned = 0
                    var rolesRevoked = 0

                    log.info("Discord RECONCILE job ${job.id}: found ${serverRoles.size} registered role(s) for server ${job.external_group_id}")

                    // Build expected role assignments: snowflake -> set of roleIds they should have.
                    // Resolve stored identity (may be username or snowflake) to snowflake immediately
                    // so that both the assignment and revocation loops use a consistent key.
                    val expectedRoles = mutableMapOf<String, MutableSet<String>>()
                    for ((_, roleGroup) in serverRoles) {
                        val memberships = client.getDiscordServerRoleMembershipsByGroup(roleGroup.external_group_id)
                        log.info("Discord RECONCILE job ${job.id}: role ${roleGroup.role_id} (${roleGroup.role_name}) has ${memberships.size} membership(s)")
                        for (membership in memberships) {
                            val members = client.getGroupMembersForGroups(listOf(membership.group_id))
                            log.info("Discord RECONCILE job ${job.id}: membership group ${membership.group_id} has ${members.size} member(s)")
                            for (m in members) {
                                val identities = client.getExternalIdentitiesForPerson(m.person_id)
                                val discordId = identities.firstOrNull { it.provider == "discord" }?.external_user_id
                                if (discordId == null) {
                                    log.info("Discord RECONCILE job ${job.id}: person ${m.person_id} has no discord identity, skipping")
                                    continue
                                }
                                val snowflake = (guildMembersByDiscordId[discordId] ?: guildMembersByUsername[discordId])?.user?.id
                                if (snowflake == null) {
                                    log.info("Discord RECONCILE job ${job.id}: person ${m.person_id} (discord=$discordId) not in guild, skipping")
                                    continue
                                }
                                log.info("Discord RECONCILE job ${job.id}: person ${m.person_id} -> snowflake $snowflake, granting role ${roleGroup.role_id}")
                                expectedRoles.getOrPut(snowflake) { mutableSetOf() }.add(roleGroup.role_id)
                            }
                        }
                    }

                    // Assign missing roles to guild members
                    for ((snowflake, roleIds) in expectedRoles) {
                        val member = guildMembersByDiscordId[snowflake] ?: continue
                        val currentRoles = member.roles.toSet()
                        for (roleId in roleIds) {
                            if (roleId !in currentRoles) {
                                captureException { discordClient.addRoleToMember(guildId, snowflake, roleId) }
                                    .onSuccess { rolesAssigned++ }
                                    .onFailure { log.warn("Failed to assign role $roleId to $snowflake: ${it.message}") }
                            }
                        }
                    }

                    // Collect all role IDs managed by any registered role on this server
                    val managedRoleIds = serverRoles.map { (_, r) -> r.role_id }.toSet()

                    // Revoke managed roles from members who are no longer in a group that grants them.
                    // Use snowflake-keyed map only — usernames are not unique enough for revocation.
                    for ((discordId, member) in guildMembersByDiscordId) {
                        val shouldHave = expectedRoles[discordId] ?: emptySet()
                        for (roleId in member.roles) {
                            if (roleId in managedRoleIds && roleId !in shouldHave) {
                                captureException { discordClient.removeRoleFromMember(guildId, discordId, roleId) }
                                    .onSuccess { rolesRevoked++ }
                                    .onFailure { log.warn("Failed to revoke role $roleId from $discordId: ${it.message}") }
                            }
                        }
                    }

                    val summary = buildString {
                        append("$healthy member(s) already in guild")
                        if (missingInvites.isNotEmpty()) {
                            append("; ${missingInvites.size} invite(s) generated: ${missingInvites.joinToString()}")
                        }
                        if (rolesAssigned > 0) append("; $rolesAssigned role(s) assigned")
                        if (rolesRevoked > 0) append("; $rolesRevoked role(s) revoked")
                    }
                    log.info("Discord RECONCILE job ${job.id} complete: $summary")
                    client.updateSyncJob(job.id, "SUCCEEDED", planSummary = summary, attemptCount = newAttempt)
                    client.updateDiscordMembershipSyncStatus(job.external_group_id, "HEALTHY")
                    for ((_, roleGroup) in serverRoles) {
                        client.updateDiscordServerRoleMembershipSyncStatus(roleGroup.external_group_id, "HEALTHY")
                    }
                }
            }
        } catch (e: Exception) {
            log.error("Discord sync job ${job.id} failed (attempt $newAttempt)", e)
            val serverRolesForError = captureException { client.getDiscordServerRoleGroupsByServer(job.external_group_id) }.getOrElse { emptyList() }
            if (newAttempt >= DISCORD_MAX_ATTEMPTS) {
                client.updateSyncJob(job.id, "EXHAUSTED", lastError = e.message?.take(2000), attemptCount = newAttempt)
                client.updateDiscordMembershipSyncStatus(job.external_group_id, "FAILED")
                for ((_, roleGroup) in serverRolesForError) {
                    client.updateDiscordServerRoleMembershipSyncStatus(roleGroup.external_group_id, "FAILED")
                }
            } else {
                val retryAt = Instant.now().plus((newAttempt * 5).toLong(), ChronoUnit.MINUTES).toString()
                client.updateSyncJob(job.id, "FAILED", lastError = e.message?.take(2000), attemptCount = newAttempt, nextRetryAt = retryAt)
                client.updateDiscordMembershipSyncStatus(job.external_group_id, "DEGRADED")
                for ((_, roleGroup) in serverRolesForError) {
                    client.updateDiscordServerRoleMembershipSyncStatus(roleGroup.external_group_id, "DEGRADED")
                }
            }
        }
    }
}
