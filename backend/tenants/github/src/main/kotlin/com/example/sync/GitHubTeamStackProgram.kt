package com.example.sync

import com.pulumi.Context
import com.pulumi.github.TeamMembership
import com.pulumi.github.TeamMembershipArgs
import kotlinx.coroutines.runBlocking

/**
 * Pulumi stack program for a single GitHub team asset.
 *
 * Declares one TeamMembership resource per resolved member. When a user is covered
 * by multiple group policies the highest role wins (MAINTAINER > MEMBER).
 */
fun githubTeamStackProgram(teamSlug: String, assetId: String, db: StackDb): (Context) -> Unit = { _ ->
    val memberships = runBlocking { resolveEffectiveTeamAccess(assetId, db) }
    for ((username, role) in memberships) {
        TeamMembership(
            "member-$username",
            TeamMembershipArgs.builder()
                .teamId(teamSlug)
                .username(username)
                .role(role)
                .build()
        )
    }
}

private val TEAM_ROLE_RANK = mapOf("MEMBER" to 0, "MAINTAINER" to 1)

private fun higherTeamRole(a: String, b: String): String =
    if ((TEAM_ROLE_RANK[b] ?: 0) > (TEAM_ROLE_RANK[a] ?: 0)) b else a

private fun teamRoleToGitHub(permission: String): String = when (permission) {
    "MAINTAINER" -> "maintainer"
    else         -> "member"
}

/** Returns a map of GitHub username → effective GitHub role for this team asset. */
suspend fun resolveEffectiveTeamAccess(assetId: String, db: StackDb): Map<String, String> {
    val policies = db.loadPoliciesForAsset(assetId)
    val effectiveRole = mutableMapOf<String, String>()
    for (policy in policies) {
        for (member in db.loadMembersForGroup(policy.groupId)) {
            val username = db.loadExternalIdentity(member.personId, "github") ?: continue
            effectiveRole.merge(username, policy.permission, ::higherTeamRole)
        }
    }
    return effectiveRole.mapValues { (_, perm) -> teamRoleToGitHub(perm) }
}
