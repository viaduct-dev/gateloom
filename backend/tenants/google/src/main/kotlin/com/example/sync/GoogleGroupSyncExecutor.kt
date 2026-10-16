package com.example.sync

import com.example.AuthenticatedSupabaseClient
import com.example.services.GoogleOrgGroupEntity
import com.example.services.SyncJobEntity
import com.pulumi.automation.LocalWorkspace
import com.pulumi.automation.PreviewOptions
import com.pulumi.automation.UpOptions
import org.slf4j.LoggerFactory
import java.time.Instant
import java.time.temporal.ChronoUnit

/** Google mutations are exclusively Pulumi GroupMember resources, never direct API writes. */
class GoogleGroupSyncExecutor(
    private val connections: Map<String, GoogleWorkspacePulumi.ProviderArgs>,
    val simulation: Boolean = false,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun lookupGroup(domain: String, email: String): GoogleWorkspacePulumi.Group {
        val normalizedDomain = domain.trim().lowercase()
        val normalizedEmail = email.trim().lowercase()
        require(normalizedEmail.substringAfter('@', "") == normalizedDomain) { "Group email must belong to the configured domain" }
        val sample = if (simulation) GoogleGroupSimulation.lookup(normalizedDomain, normalizedEmail) else null
        val args = if (simulation) null else connections[normalizedDomain] ?: error("Google connection not configured for $normalizedDomain")
        LocalWorkspace.createOrSelectStack(
            if (simulation) GoogleGroupSimulation.PROJECT else "gateloom-google", "lookup-${googleMemberResourceName(normalizedEmail).removePrefix("member-")}",
            { ctx ->
                val group = sample ?: run {
                    val packageRef = GoogleWorkspacePulumi.registerPackage()
                    val provider = GoogleWorkspacePulumi.Provider(requireNotNull(args), packageRef)
                    GoogleWorkspacePulumi.getGroup(normalizedEmail, provider, packageRef).join()
                }
                ctx.export("groupId", group.id())
                ctx.export("email", group.email())
                ctx.export("name", group.name())
            }, if (simulation) GoogleGroupSimulation.workspaceOptions() else pulumiWorkspaceOptions(),
        ).use { stack ->
            val outputs = stack.up().outputs()
            return GoogleWorkspacePulumi.Group.builder()
                .id(outputs.getValue("groupId").value() as String)
                .email(outputs.getValue("email").value() as String)
                .name(outputs.getValue("name").value() as String).build()
        }
    }

    suspend fun execute(client: AuthenticatedSupabaseClient, job: SyncJobEntity, target: GoogleOrgGroupEntity) {
        val attempt = job.attempt_count + 1
        var validationError: String? = null
        client.updateSyncJob(job.id, "RUNNING", attemptCount = attempt)
        try {
            require(job.action in setOf("PREVIEW_ASSET", "RECONCILE_ASSET", "CLEAR_ASSET")) { "Unsupported Google Group action" }
            val providerId = requireNotNull(target.provider_group_id)
            GoogleGroupSimulation.validateTarget(providerId, simulation)
            if (simulation) require(target.domain == GoogleGroupSimulation.DOMAIN) { "Unexpected simulation domain" }
            val args = if (simulation) null else connections[target.domain] ?: error("Google connection not configured for ${target.domain}")
            val db = activeGoogleGroupStackDb(client)
            val desired = if (job.action == "CLEAR_ASSET") emptySet() else resolveGoogleGroupMembers(job.external_group_id, db)
            var previous = emptyMap<String, String>()
            LocalWorkspace.createOrSelectStack(
                if (simulation) GoogleGroupSimulation.PROJECT else "gateloom-google", "group-${job.external_group_id}",
                if (simulation) GoogleGroupSimulation.stackProgram(desired) { previous }
                else googleGroupStackProgram(requireNotNull(args), providerId, desired, { previous }, { validationError = it }),
                if (simulation) GoogleGroupSimulation.workspaceOptions() else pulumiWorkspaceOptions(),
            ).use { stack ->
                val deployment = stack.exportStack().deployment()
                previous = if (simulation) GoogleGroupSimulation.managedMemberships(deployment) else managedGoogleMemberships(deployment, providerId)
                val resourceSummary = if (job.action == "PREVIEW_ASSET") {
                    stack.preview(PreviewOptions.builder().diff(true).build()).changeSummary().toString()
                } else {
                    stack.up(UpOptions.builder().diff(true).build()).summary()?.resourceChanges().toString()
                }
                val summary = if (simulation) GoogleGroupSimulation.summary(desired, previous) else resourceSummary
                client.updateSyncJob(job.id, "SUCCEEDED", planSummary = summary, attemptCount = attempt)
                if (job.action != "PREVIEW_ASSET") {
                    client.updateGoogleMembershipSyncStatus(job.external_group_id, "HEALTHY")
                    // Edits while this job was RUNNING may have coalesced into its active-job
                    // index entry. Re-read after releasing that entry so those edits get a job.
                    if (job.action == "RECONCILE_ASSET" && resolveGoogleGroupMembers(job.external_group_id, db) != desired) {
                        client.createSyncJob(job.external_group_id, "GOOGLE_GROUP", "google", "RECONCILE_ASSET")
                    }
                    archiveDeletingGroups(client, job.external_group_id)
                }
            }
        } catch (e: Exception) {
            // Provider output may contain credentials; expose a bounded diagnostic without logging inputs.
            log.warn("Google Group sync {} failed ({})", job.id, e.javaClass.simpleName)
            val exhausted = attempt >= 3
            val diagnostic = validationError ?: when {
                e is IllegalArgumentException -> e.message
                simulation -> "Google simulation failed; check the local Pulumi installation and state availability"
                else -> "Google membership sync failed; check provider credentials, permissions, and Pulumi availability"
            }
            client.updateSyncJob(job.id, if (exhausted) "EXHAUSTED" else "FAILED",
                lastError = diagnostic?.take(2000), attemptCount = attempt,
                nextRetryAt = if (exhausted) null else Instant.now().plus(attempt * 5L, ChronoUnit.MINUTES).toString())
            if (job.action != "PREVIEW_ASSET") client.updateGoogleMembershipSyncStatus(job.external_group_id, if (exhausted) "FAILED" else "DEGRADED")
        }
    }

    private suspend fun archiveDeletingGroups(client: AuthenticatedSupabaseClient, assetId: String) {
        for (groupId in client.getGroupIdsWithMembershipsOnExternalGroup(assetId)) {
            if (client.getGroupById(groupId)?.status != "DELETING") continue
            val pending = client.getExternalGroupsAffectedByGroup(groupId)
                .any { client.hasPendingReconcileJobsForExternalGroup(it.assetId) }
            if (!pending) client.updateGroupStatus(groupId, "ARCHIVED")
        }
    }

    companion object {
        fun fromEnv(): GoogleGroupSyncExecutor {
            val simulation = System.getenv("GOOGLE_GROUP_SIMULATION").equals("true", ignoreCase = true)
            return GoogleGroupSyncExecutor(
                if (simulation) emptyMap() else (System.getenv("GOOGLE_DOMAINS") ?: "").split(',').map { it.trim().lowercase() }
                    .filter { it.isNotEmpty() }.mapNotNull { domain ->
                        val key = domain.uppercase().replace('.', '_').replace('-', '_')
                        val credentials = System.getenv("GOOGLE_SERVICE_ACCOUNT_JSON_$key") ?: return@mapNotNull null
                        val admin = System.getenv("GOOGLE_ADMIN_EMAIL_$key") ?: return@mapNotNull null
                        val customerId = System.getenv("GOOGLE_CUSTOMER_ID_$key") ?: return@mapNotNull null
                        domain to GoogleWorkspacePulumi.ProviderArgs(credentials, customerId, admin)
                    }.toMap(), simulation,
            )
        }
    }
}

internal fun activeGoogleGroupStackDb(client: AuthenticatedSupabaseClient): StackDb =
    object : StackDb by SupabaseStackDb(client, "GOOGLE_GROUP") {
        override suspend fun loadPoliciesForAsset(assetId: String): List<PolicyRow> =
            client.getGoogleOrgMembershipsByGroup(assetId).filter {
                requireNotNull(client.getGroupById(it.group_id)) { "Mapped Gateloom group not found" }.status == "ACTIVE"
            }.map { PolicyRow(it.group_id, "MEMBER") }
    }

internal fun managedGoogleMemberships(deployment: Map<String, Any>, providerGroupId: String): Map<String, String> {
    val resources = deployment["resources"] as? List<*> ?: return emptyMap()
    return resources.mapNotNull { row ->
        val resource = row as? Map<*, *> ?: return@mapNotNull null
        if (resource["type"] != "googleworkspace:index/groupMember:GroupMember") return@mapNotNull null
        val inputs = resource["inputs"] as? Map<*, *> ?: error("Missing Google membership state inputs")
        require(inputs["groupId"] == providerGroupId && inputs["role"] == "MEMBER") { "Unexpected Google membership state ownership" }
        val email = (inputs["email"] as? String)?.lowercase() ?: error("Missing Google membership email in state")
        val providerMemberId = (resource["id"] as? String)?.substringAfterLast('/')
            ?: error("Missing Google membership provider ID in state")
        email to providerMemberId
    }.toMap()
}
