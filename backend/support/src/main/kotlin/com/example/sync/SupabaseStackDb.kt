package com.example.sync

import com.example.AuthenticatedSupabaseClient

class SupabaseStackDb(
    private val client: AuthenticatedSupabaseClient,
    private val groupType: String = "GITHUB_TEAM",
) : StackDb {
    override suspend fun loadPoliciesForAsset(assetId: String): List<PolicyRow> = when (groupType) {
        "GITHUB_TEAM"   -> client.getGitHubTeamMembershipsByGroup(assetId).map { PolicyRow(it.group_id, it.permission) }
        "GOOGLE_GROUP"  -> client.getGoogleOrgMembershipsByGroup(assetId).map { PolicyRow(it.group_id, "MEMBER") }
        "ASANA_PROJECT" -> client.getAsanaProjectMembershipsByGroup(assetId).map { PolicyRow(it.group_id, it.permission) }
        else            -> emptyList()
    }

    override suspend fun loadMembersForGroup(groupId: String): List<MemberRow> =
        client.getGroupMembers(groupId).map { MemberRow(it.person_id) }

    override suspend fun loadExternalIdentity(personId: String, provider: String): String? =
        client.getExternalIdentitiesForPerson(personId)
            .firstOrNull { it.provider == provider }
            ?.external_username
}

object EmptyStackDb : StackDb {
    override suspend fun loadPoliciesForAsset(assetId: String): List<PolicyRow> = emptyList()
    override suspend fun loadMembersForGroup(groupId: String): List<MemberRow> = emptyList()
    override suspend fun loadExternalIdentity(personId: String, provider: String): String? = null
}
