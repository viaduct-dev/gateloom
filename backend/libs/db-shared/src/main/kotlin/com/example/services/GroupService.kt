package com.example.services

import com.example.AuthenticatedSupabaseClient
import com.example.SupabaseService
import com.example.config.RequestContext

// CheckboxGroupEntity/GroupMemberEntity/CreateGroupInput/AddMemberInput moved to
// libs:db-shared's GroupEntities.kt when tenants:auth was split out: the Viaduct module plugin
// forbids one module depending directly on another, so AuthenticatedSupabaseClient's return
// types (and anything else a non-db module needs) have to live in a plain library instead.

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
