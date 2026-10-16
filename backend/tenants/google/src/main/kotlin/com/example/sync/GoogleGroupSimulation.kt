package com.example.sync

import com.pulumi.Context
import com.pulumi.automation.LocalWorkspaceOptions
import com.pulumi.core.Output
import com.pulumi.resources.ComponentResource
import com.pulumi.resources.ComponentResourceOptions
import com.pulumi.resources.ResourceArgs

/** Local Pulumi components model membership without loading a Google provider or credentials. */
object GoogleGroupSimulation {
    const val DOMAIN = "gateloom.test"
    const val EMAIL = "docs@gateloom.test"
    const val GROUP_ID = "gateloom-simulated-docs"
    const val PROJECT = "gateloom-google-simulation"
    const val MEMBER_TYPE = "gateloom:googleSimulation:Member"

    fun workspaceOptions(): LocalWorkspaceOptions {
        val backend = System.getenv("GOOGLE_GROUP_SIMULATION_BACKEND_URL") ?: "file://~"
        require(backend.startsWith("file://")) { "Google simulation requires a local file:// Pulumi backend" }
        return LocalWorkspaceOptions.builder().environmentVariables(mapOf(
            "PULUMI_BACKEND_URL" to backend,
            "PULUMI_CONFIG_PASSPHRASE" to "",
            "PULUMI_SKIP_UPDATE_CHECK" to "true",
        )).build()
    }

    val organizationMembers = listOf(
        GoogleGroupMember("owner@$DOMAIN", "OWNER", memberId = "sample-owner"),
        GoogleGroupMember("unmanaged@$DOMAIN", "MEMBER", memberId = "sample-unmanaged"),
    )

    fun lookup(domain: String, email: String): GoogleWorkspacePulumi.Group {
        require(domain == DOMAIN && email == EMAIL) {
            "Google simulation provides only $EMAIL in domain $DOMAIN"
        }
        return GoogleWorkspacePulumi.Group.builder().id(GROUP_ID).email(EMAIL).name("Sample Docs Access").build()
    }

    fun validateTarget(providerGroupId: String, simulation: Boolean) {
        if (simulation) {
            require(providerGroupId == GROUP_ID) { "Simulation cannot sync a live Google Group; register $EMAIL" }
        } else {
            require(!providerGroupId.startsWith("gateloom-simulated-")) {
                "This Google Group belongs to simulation mode; enable GOOGLE_GROUP_SIMULATION or register a live group"
            }
        }
    }

    fun plan(desired: Set<String>, previous: Map<String, String>): GoogleMembershipPlan =
        planGoogleGroupMemberships(desired, previous.keys,
            organizationMembers + previous.map { (email, id) -> GoogleGroupMember(email, "MEMBER", memberId = id) }, previous)

    fun summary(desired: Set<String>, previous: Map<String, String>): String {
        val plan = plan(desired, previous)
        return "Simulation — add: ${emails(plan.managed - previous.keys)}; remove: ${emails(previous.keys - plan.managed)}; " +
            "managed: ${emails(plan.managed)}; organization members preserved: ${emails(organizationMembers.map { it.email }.toSet())}"
    }

    private fun emails(values: Set<String>) = values.sorted().joinToString().ifEmpty { "none" }

    fun stackProgram(desired: Set<String>, previous: () -> Map<String, String>): (Context) -> Unit = { ctx ->
        val plan = plan(desired, previous())
        plan.managed.sorted().forEach { Membership(it) }
        // Automation SDK 1.13.2 decodes stack outputs as strings; export scalar summaries.
        ctx.export("managedMemberships", plan.managed.sorted().joinToString(", "))
        ctx.export("organizationMemberships", organizationMembers.joinToString(", ") { "${it.email} (${it.role})" })
    }

    private class Membership(email: String) : ComponentResource(
        MEMBER_TYPE, googleMemberResourceName(email), ResourceArgs.Empty, ComponentResourceOptions.Empty,
    ) {
        init {
            registerOutputs(mapOf("groupId" to Output.of(GROUP_ID), "email" to Output.of(email),
                "role" to Output.of("MEMBER"), "memberId" to Output.of(googleMemberResourceName(email))))
        }
    }

    fun managedMemberships(deployment: Map<String, Any>): Map<String, String> =
        (deployment["resources"] as? List<*>).orEmpty().mapNotNull { row ->
            val resource = row as? Map<*, *> ?: return@mapNotNull null
            if (resource["type"] != MEMBER_TYPE) return@mapNotNull null
            val outputs = resource["outputs"] as? Map<*, *> ?: error("Missing simulated membership state")
            require(outputs["groupId"] == GROUP_ID && outputs["role"] == "MEMBER") { "Unexpected simulated membership ownership" }
            requireNotNull(outputs["email"] as? String) to requireNotNull(outputs["memberId"] as? String)
        }.toMap()
}
