package com.example.sync

import com.pulumi.Context
import com.pulumi.github.Membership
import com.pulumi.github.MembershipArgs
import kotlinx.coroutines.runBlocking

/**
 * Pulumi stack program for a GitHub org external group.
 *
 * Declares one Membership resource per resolved org member. When a user is covered
 * by multiple group policies the highest role wins (MEMBER is the only valid role
 * for org membership via ViaAccess).
 */
fun githubOrgStackProgram(orgName: String, externalGroupId: String, db: StackDb): (Context) -> Unit = { _ ->
    val memberships = runBlocking { resolveEffectiveOrgAccess(externalGroupId, db) }
    for (username in memberships) {
        Membership(
            "member-$username",
            MembershipArgs.builder()
                .username(username)
                .role("member")
                .build()
        )
    }
}

/** Returns the set of GitHub usernames that ViaAccess should provision into the org. */
suspend fun resolveEffectiveOrgAccess(externalGroupId: String, db: StackDb): Set<String> {
    val policies = db.loadPoliciesForAsset(externalGroupId)
    val members = mutableSetOf<String>()
    for (policy in policies) {
        for (member in db.loadMembersForGroup(policy.groupId)) {
            val username = db.loadExternalIdentity(member.personId, "github") ?: continue
            members += username
        }
    }
    return members
}
