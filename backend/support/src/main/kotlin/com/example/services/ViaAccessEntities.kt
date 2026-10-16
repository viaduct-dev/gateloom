package com.example.services

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ExternalGroupEntity(
    @SerialName("id") val databaseId: String,
    @SerialName("_uuid_id") val uuidId: String? = null,
    val group_type: String,
    val tenant_name: String,
    val external_id: String,
    val name: String,
    val requestable: Boolean = false,
    val created_at: String
) {
    val id: String get() = uuidId ?: databaseId
}

@Serializable
data class ExternalGroupAccessEntity(
    // After encode_node_ids migration, external_group_accesses.id is a GENERATED TEXT GlobalID.
    // _uuid_id is the actual UUID PK used for REST API filters.
    @SerialName("_uuid_id") val id: String,
    val policy_type: String,
    val group_id: String,
    val external_group_id: String,
    val permission: String,
    val sync_status: String,
    val created_at: String
)

@Serializable
data class TenantAssetEntity(
    @SerialName("_uuid_id") val id: String,
    val tenant_name: String,
    val created_at: String
)

@Serializable
data class TenantAssetPolicyEntity(
    @SerialName("_uuid_id") val id: String,
    val tenant_asset_id: String,
    val group_id: String,
    val permission: String,
    val created_at: String
)

@Serializable
data class GitHubTeamGroupEntity(
    val id: String,
    val org: String,
    val slug: String
)

@Serializable
data class GitHubOrgGroupEntity(
    val id: String,
    val org: String
)

@Serializable
data class GitHubTeamMembershipEntity(
    val id: String,
    val external_group_id: String,
    val group_id: String,
    val permission: String,
    val sync_status: String
)

@Serializable
data class AsanaProjectGroupEntity(
    val id: String,
    val gid: String
)

@Serializable
data class AsanaProjectMembershipEntity(
    val id: String,
    val external_group_id: String,
    val group_id: String,
    val permission: String,
    val sync_status: String
)

@Serializable
data class DiscordOrgGroupEntity(val id: String, val guild_id: String, val guild_name: String)

@Serializable
data class GoogleOrgGroupEntity(
    val id: String,
    val domain: String,
    val provider_group_id: String? = null,
    val email: String? = null,
)

@Serializable
data class DiscordOrgMembershipEntity(
    val id: String,
    val external_group_id: String,
    val group_id: String,
    val permission: String,
    val sync_status: String
)

@Serializable
data class DiscordServerRoleGroupEntity(
    // After V20260901000000, id is a GENERATED TEXT GlobalID. _uuid_id is the actual UUID
    // PK used for REST API filters — same convention as ExternalGroupAccessEntity.
    @SerialName("_uuid_id") val id: String,
    val external_group_id: String,
    val server_id: String,
    val role_id: String,
    val role_name: String,
)

@Serializable
data class DiscordServerRoleMembershipEntity(
    val id: String,
    val external_group_id: String,
    val group_id: String,
    val permission: String,
    val sync_status: String,
)

@Serializable
data class GoogleOrgMembershipEntity(
    val id: String,
    val external_group_id: String,
    val group_id: String,
    val permission: String,
    val sync_status: String
)

@Serializable
data class GitHubOrgMembershipEntity(
    val id: String,
    val external_group_id: String,
    val group_id: String,
    val permission: String,
    val sync_status: String
)

@Serializable
data class SyncJobEntity(
    @SerialName("id") val databaseId: String,
    @SerialName("_uuid_id") val uuidId: String? = null,
    val external_group_id: String,
    val group_type: String,
    val tenant_name: String,
    val action: String,
    val status: String,
    val attempt_count: Int,
    val next_retry_at: String? = null,
    val last_error: String? = null,
    val plan_summary: String? = null,
    val created_at: String,
    val completed_at: String? = null
) {
    val id: String get() = uuidId ?: databaseId
}

@Serializable
data class PersonEntity(
    @SerialName("id") val databaseId: String,
    @SerialName("_uuid_id") val uuidId: String? = null,
    val display_name: String? = null,
    val email: String? = null,
    val auth_user_id: String? = null,
    val created_at: String
) {
    val id: String get() = uuidId ?: databaseId
}

@Serializable
data class ExternalIdentityEntity(
    @SerialName("id") val databaseId: String,
    @SerialName("_uuid_id") val uuidId: String? = null,
    val person_id: String,
    val provider: String,
    val external_user_id: String,
    val external_username: String,
    val verified_at: String? = null,
    val created_at: String,
) {
    val id: String get() = uuidId ?: databaseId
}

@Serializable
data class AccessRequestEntity(
    @SerialName("_uuid_id") val id: String,
    val tenant_name: String,
    val external_group_id: String,
    val group_id: String,
    val requested_permission: String,
    val status: String,
    val requested_by: String,
    val reviewed_by: String? = null,
    val requested_at: String,
    val reviewed_at: String? = null,
    val reviewer_note: String? = null
)

@Serializable
data class ImportRequestEntity(
    @SerialName("_uuid_id") val id: String,
    val tenant_name: String,
    val team_slug: String,
    val team_name: String,
    val org: String,
    val group_name: String,
    val status: String,
    val requested_by: String,
    val reviewed_by: String? = null,
    val requested_at: String,
    val reviewed_at: String? = null,
    val reviewer_note: String? = null,
    val result_group_id: String? = null,
    val result_imported: Int? = null,
    val result_already_member: Int? = null,
)

// Join entity for cross-tenant policy summary queries
@Serializable
data class PolicySummaryRow(
    val id: String,
    val external_group_id: String,
    val group_type: String,
    val group_name: String,
    val external_id: String,
    val permission: String,
    val sync_status: String,
    val last_error: String? = null
)

@Serializable
data class OnboardingRequestEntity(
    @SerialName("_uuid_id") val id: String,
    val person_id: String,
    val status: String,
    val github_username: String? = null,
    val github_user_id: String? = null,
    val discord_username: String? = null,
    val discord_user_id: String? = null,
    val google_email: String? = null,
    val notification_email: String? = null,
    val submitted_at: String? = null,
    val reviewed_by: String? = null,
    val reviewed_at: String? = null,
    val reviewer_note: String? = null,
    val created_at: String,
    val requires_approval: Boolean = false,
)
