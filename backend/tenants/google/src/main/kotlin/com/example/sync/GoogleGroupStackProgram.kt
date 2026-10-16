package com.example.sync

import com.pulumi.Context
import java.security.MessageDigest

data class GoogleGroupMember(val email: String, val role: String, val type: String = "USER", val memberId: String? = null)
data class GoogleMembershipPlan(val managed: Set<String>, val preserved: Set<String>)

/** Missing identities must block the entire sync rather than silently revoke access. */
suspend fun resolveGoogleGroupMembers(assetId: String, db: StackDb): Set<String> {
    val people = db.loadPoliciesForAsset(assetId).flatMap { db.loadMembersForGroup(it.groupId) }
        .map { it.personId }.toSet()
    val missing = mutableListOf<String>()
    val emails = people.mapNotNull { personId ->
        db.loadExternalIdentity(personId, "google")?.trim()?.lowercase()
            ?.takeIf { it.matches(Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) }
            ?: run { missing += personId; null }
    }.toSet()
    require(missing.isEmpty()) { "Missing or invalid Google identities for: ${missing.joinToString()}" }
    return emails
}

/** Never adopt pre-existing memberships; never demote/delete an externally promoted member. */
fun planGoogleGroupMemberships(
    desired: Set<String>,
    previouslyManaged: Set<String>,
    liveMembers: List<GoogleGroupMember>,
    previousMemberIds: Map<String, String> = emptyMap(),
): GoogleMembershipPlan {
    val live = liveMembers.associateBy { it.email.lowercase() }
    val byId = liveMembers.filter { it.memberId != null }.associateBy { it.memberId }
    val promoted = previouslyManaged.filter { email ->
        val member = previousMemberIds[email]?.let { byId[it] } ?: live[email]
        member?.let { it.role != "MEMBER" || it.type != "USER" || it.email.lowercase() != email } == true
    }
    require(promoted.isEmpty()) {
        "Organization changed managed Google memberships; release them from Pulumi state before syncing: ${promoted.joinToString()}"
    }
    val preserved = desired.filter { it in live && it !in previouslyManaged }.toSet()
    return GoogleMembershipPlan(desired - preserved, preserved)
}

internal fun googleMemberResourceName(email: String): String = "member-" +
    MessageDigest.getInstance("SHA-256").digest(email.toByteArray())
        .joinToString("") { "%02x".format(it) }

fun googleGroupStackProgram(
    providerArgs: GoogleWorkspacePulumi.ProviderArgs,
    providerGroupId: String,
    desired: Set<String>,
    previouslyManaged: () -> Map<String, String>,
    onValidationFailure: (String) -> Unit = {},
): (Context) -> Unit = { ctx ->
    val packageRef = GoogleWorkspacePulumi.registerPackage()
    val provider = GoogleWorkspacePulumi.Provider(providerArgs, packageRef)
    val live = GoogleWorkspacePulumi.getMembers(providerGroupId, provider, packageRef).join().members()
        .mapNotNull { member -> member.email()?.let { GoogleGroupMember(it, member.role(), member.type(), member.id()) } }
    val previous = previouslyManaged()
    val plan = try {
        planGoogleGroupMemberships(desired, previous.keys, live, previous)
    } catch (e: IllegalArgumentException) {
        onValidationFailure(requireNotNull(e.message))
        throw e
    }
    plan.managed.sorted().forEach { email ->
        GoogleWorkspacePulumi.Member(googleMemberResourceName(email), providerGroupId, email, provider, packageRef)
    }
    // Automation SDK 1.13.2 expects scalar stack outputs.
    ctx.export("preservedMemberships", plan.preserved.sorted().joinToString(", "))
}
