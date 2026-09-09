package com.example.services

import com.example.AuthenticatedSupabaseClient
import com.example.SupabaseService
import com.example.config.RequestContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CheckboxGroupEntity(
    // After the encode_node_ids migration, the groups table PK is _uuid_id (UUID).
    // The `id` column is a GENERATED TEXT column containing the encoded GlobalID.
    // We map _uuid_id → id here so all call sites that pass id to globalIDFor()
    // or use it as a UUID filter key continue to receive the raw UUID.
    @SerialName("_uuid_id") val id: String,
    val name: String,
    val description: String? = null,
    val created_by: String,
    val status: String = "ACTIVE",
    val created_at: String,
    val updated_at: String
)

@Serializable
data class GroupMemberEntity(
    @SerialName("_uuid_id") val id: String,
    val group_id: String,
    val person_id: String,
    val joined_at: String
)

@Serializable
data class CreateGroupInput(
    val name: String,
    val description: String? = null,
    val created_by: String
)

@Serializable
data class AddMemberInput(
    val group_id: String,
    val person_id: String
)

/**
 * Service for managing checkbox groups and group memberships.
 * Handles group creation, membership checks, and group-related queries.
 */
open class GroupService(
    internal val supabaseService: SupabaseService
) {
    /**
     * Database RLS combines membership, creator, admin, and request-review visibility.
     * Cache that authoritative result for all Group checks in this request.
     */
    open suspend fun visibleGroupIds(requestContext: RequestContext): Set<String> {
        requestContext.cachedVisibleGroupIds?.let { return it }
        return requestContext.authenticatedClient.getVisibleGroupIds().also {
            requestContext.cachedVisibleGroupIds = it
        }
    }

    /**
     * Get all groups that a user is a member of.
     */
    suspend fun getUserGroups(authenticatedClient: AuthenticatedSupabaseClient): List<CheckboxGroupEntity> {
        return authenticatedClient.getGroups()
    }

    /**
     * Get a specific group by ID.
     */
    suspend fun getGroupById(authenticatedClient: AuthenticatedSupabaseClient, groupId: String): CheckboxGroupEntity? {
        return authenticatedClient.getGroupById(groupId)
    }

    /**
     * Create a new checkbox group.
     * The creator is automatically added as a member via database trigger.
     */
    suspend fun createGroup(
        authenticatedClient: AuthenticatedSupabaseClient,
        name: String,
        description: String?,
        createdBy: String
    ): CheckboxGroupEntity {
        return authenticatedClient.createGroup(name, description, createdBy)
    }

    /**
     * Get all members of a group.
     */
    suspend fun getGroupMembers(authenticatedClient: AuthenticatedSupabaseClient, groupId: String): List<GroupMemberEntity> {
        return authenticatedClient.getGroupMembers(groupId)
    }

    /**
     * Add a member to a group.
     */
    suspend fun addGroupMember(
        authenticatedClient: AuthenticatedSupabaseClient,
        groupId: String,
        personId: String
    ): GroupMemberEntity {
        return authenticatedClient.addGroupMember(groupId, personId)
    }

    suspend fun addGroupMember(
        authenticatedClient: AuthenticatedSupabaseClient,
        input: viaduct.api.grts.AddGroupMemberInput,
    ): GroupMemberEntity = authenticatedClient.addGroupMember(input)

    /**
     * Remove a member from a group.
     */
    suspend fun removeGroupMember(
        authenticatedClient: AuthenticatedSupabaseClient,
        groupId: String,
        personId: String
    ): Boolean {
        return authenticatedClient.removeGroupMember(groupId, personId)
    }

    suspend fun updateGroupStatus(
        authenticatedClient: AuthenticatedSupabaseClient,
        groupId: String,
        status: String
    ): CheckboxGroupEntity {
        return authenticatedClient.updateGroupStatus(groupId, status)
    }
}
