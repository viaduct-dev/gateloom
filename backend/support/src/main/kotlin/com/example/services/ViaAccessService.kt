package com.example.services

import com.example.AuthenticatedSupabaseClient

open class ViaAccessService(
    internal val supabaseService: com.example.SupabaseService
) {
    open suspend fun getTenantAssets(client: AuthenticatedSupabaseClient): List<TenantAssetEntity> =
        client.getTenantAssets()

    open suspend fun getTenantAssetByName(client: AuthenticatedSupabaseClient, tenantName: String): TenantAssetEntity? =
        client.getTenantAssetByName(tenantName)

    open suspend fun getTenantAssetById(client: AuthenticatedSupabaseClient, id: String): TenantAssetEntity? =
        client.getTenantAssetById(id)

    open suspend fun getTenantAssetPolicies(client: AuthenticatedSupabaseClient, tenantAssetId: String): List<TenantAssetPolicyEntity> =
        client.getTenantAssetPolicies(tenantAssetId)

    open suspend fun createTenantAssetPolicy(
        client: AuthenticatedSupabaseClient,
        tenantAssetId: String,
        groupId: String,
        permission: String
    ): TenantAssetPolicyEntity = client.createTenantAssetPolicy(tenantAssetId, groupId, permission)

    open suspend fun deleteTenantAssetPolicy(client: AuthenticatedSupabaseClient, id: String): Boolean =
        client.deleteTenantAssetPolicy(id)

    open suspend fun getSyncJob(client: AuthenticatedSupabaseClient, id: String): SyncJobEntity? =
        client.getSyncJobById(id)

    open suspend fun createSyncJob(
        client: AuthenticatedSupabaseClient,
        externalGroupId: String,
        groupType: String,
        tenantName: String,
        action: String
    ): SyncJobEntity = client.createSyncJob(externalGroupId, groupType, tenantName, action)

    open suspend fun getExternalIdentitiesForPerson(client: AuthenticatedSupabaseClient, personId: String): List<ExternalIdentityEntity> =
        client.getExternalIdentitiesForPerson(personId)

    open suspend fun upsertExternalIdentity(
        client: AuthenticatedSupabaseClient,
        personId: String,
        provider: String,
        externalUserId: String,
        externalUsername: String,
        verified: Boolean = false
    ): ExternalIdentityEntity = client.upsertExternalIdentity(personId, provider, externalUserId, externalUsername, verified)

    open suspend fun getOrCreatePerson(
        client: AuthenticatedSupabaseClient,
        displayName: String? = null,
        email: String? = null,
    ): PersonEntity = client.upsertPerson(displayName = displayName, email = email)

    open suspend fun mergePersons(
        client: AuthenticatedSupabaseClient,
        targetPersonId: String,
        sourcePersonId: String
    ): Boolean = client.mergePersons(targetPersonId, sourcePersonId)

    open suspend fun getPolicySummaryForGroup(client: AuthenticatedSupabaseClient, groupId: String): List<PolicySummaryRow> =
        client.getPolicySummaryForGroup(groupId)

    // ── GitHub team groups ──────────────────────────────────────────────────

    open suspend fun getGitHubTeamGroups(client: AuthenticatedSupabaseClient): List<Pair<ExternalGroupEntity, GitHubTeamGroupEntity>> =
        client.getGitHubTeamGroups()

    open suspend fun createGitHubTeamGroup(
        client: AuthenticatedSupabaseClient,
        org: String,
        slug: String,
        name: String
    ): Pair<ExternalGroupEntity, GitHubTeamGroupEntity> = client.createGitHubTeamGroup(org, slug, name)

    open suspend fun getGitHubOrgGroups(client: AuthenticatedSupabaseClient): List<Pair<ExternalGroupEntity, GitHubOrgGroupEntity>> =
        client.getGitHubOrgGroups()

    open suspend fun createGitHubOrgGroup(
        client: AuthenticatedSupabaseClient,
        org: String,
        name: String
    ): Pair<ExternalGroupEntity, GitHubOrgGroupEntity> = client.createGitHubOrgGroup(org, name)

    open suspend fun getGitHubTeamMembershipsByGroup(client: AuthenticatedSupabaseClient, externalGroupId: String): List<GitHubTeamMembershipEntity> =
        client.getGitHubTeamMembershipsByGroup(externalGroupId)

    open suspend fun createGitHubTeamMembership(
        client: AuthenticatedSupabaseClient,
        externalGroupId: String,
        groupId: String,
        permission: String
    ): GitHubTeamMembershipEntity = client.createGitHubTeamMembership(externalGroupId, groupId, permission)

    open suspend fun upsertGitHubTeamMembership(
        client: AuthenticatedSupabaseClient,
        externalGroupId: String,
        groupId: String,
        permission: String
    ): GitHubTeamMembershipEntity = client.upsertGitHubTeamMembership(externalGroupId, groupId, permission)

    open suspend fun deleteGitHubTeamMembership(client: AuthenticatedSupabaseClient, id: String): Boolean =
        client.deleteGitHubTeamMembership(id)

    // ── GitHub org memberships ──────────────────────────────────────────────

    open suspend fun getGitHubOrgMembershipsByGroup(client: AuthenticatedSupabaseClient, externalGroupId: String): List<GitHubOrgMembershipEntity> =
        client.getGitHubOrgMembershipsByGroup(externalGroupId)

    open suspend fun createGitHubOrgMembership(
        client: AuthenticatedSupabaseClient,
        externalGroupId: String,
        groupId: String,
        permission: String
    ): GitHubOrgMembershipEntity = client.createGitHubOrgMembership(externalGroupId, groupId, permission)

    open suspend fun deleteGitHubOrgMembership(client: AuthenticatedSupabaseClient, id: String): Boolean =
        client.deleteGitHubOrgMembership(id)

    // ── Asana project groups ────────────────────────────────────────────────

    open suspend fun getAsanaProjectGroups(client: AuthenticatedSupabaseClient): List<Pair<ExternalGroupEntity, AsanaProjectGroupEntity>> =
        client.getAsanaProjectGroups()

    open suspend fun getAsanaProjectGroupById(client: AuthenticatedSupabaseClient, id: String): Pair<ExternalGroupEntity, AsanaProjectGroupEntity>? =
        client.getAsanaProjectGroupById(id)

    open suspend fun createAsanaProjectGroup(
        client: AuthenticatedSupabaseClient,
        gid: String,
        name: String
    ): Pair<ExternalGroupEntity, AsanaProjectGroupEntity> = client.createAsanaProjectGroup(gid, name)

    open suspend fun getAsanaProjectMembershipsByGroup(client: AuthenticatedSupabaseClient, externalGroupId: String): List<AsanaProjectMembershipEntity> =
        client.getAsanaProjectMembershipsByGroup(externalGroupId)

    open suspend fun createAsanaProjectMembership(
        client: AuthenticatedSupabaseClient,
        externalGroupId: String,
        groupId: String,
        permission: String
    ): AsanaProjectMembershipEntity = client.createAsanaProjectMembership(externalGroupId, groupId, permission)

    open suspend fun deleteAsanaProjectMembership(client: AuthenticatedSupabaseClient, id: String): Boolean =
        client.deleteAsanaProjectMembership(id)

    // ── Discord server groups ───────────────────────────────────────────────

    open suspend fun getDiscordOrgGroups(client: AuthenticatedSupabaseClient): List<Pair<ExternalGroupEntity, DiscordOrgGroupEntity>> =
        client.getDiscordOrgGroups()

    open suspend fun createDiscordOrgGroup(
        client: AuthenticatedSupabaseClient,
        guildId: String,
        guildName: String
    ): Pair<ExternalGroupEntity, DiscordOrgGroupEntity> = client.createDiscordOrgGroup(guildId, guildName)

    open suspend fun getDiscordOrgMembershipsByGroup(client: AuthenticatedSupabaseClient, externalGroupId: String): List<DiscordOrgMembershipEntity> =
        client.getDiscordOrgMembershipsByGroup(externalGroupId)

    open suspend fun createDiscordOrgMembership(
        client: AuthenticatedSupabaseClient,
        externalGroupId: String,
        groupId: String,
        permission: String
    ): DiscordOrgMembershipEntity = client.createDiscordOrgMembership(externalGroupId, groupId, permission)

    open suspend fun upsertDiscordOrgMembership(
        client: AuthenticatedSupabaseClient,
        externalGroupId: String,
        groupId: String,
        permission: String
    ): DiscordOrgMembershipEntity = client.upsertDiscordOrgMembership(externalGroupId, groupId, permission)

    open suspend fun deleteDiscordOrgMembership(client: AuthenticatedSupabaseClient, id: String): Boolean =
        client.deleteDiscordOrgMembership(id)

    // ── Discord server roles ────────────────────────────────────────────────

    open suspend fun getDiscordServerRoleGroups(client: AuthenticatedSupabaseClient): List<Pair<ExternalGroupEntity, DiscordServerRoleGroupEntity>> =
        client.getDiscordServerRoleGroups()

    open suspend fun getDiscordServerRoleGroupsByServer(client: AuthenticatedSupabaseClient, serverId: String): List<Pair<ExternalGroupEntity, DiscordServerRoleGroupEntity>> =
        client.getDiscordServerRoleGroupsByServer(serverId)

    open suspend fun createDiscordServerRoleGroup(client: AuthenticatedSupabaseClient, serverId: String, roleId: String, roleName: String): Pair<ExternalGroupEntity, DiscordServerRoleGroupEntity> =
        client.createDiscordServerRoleGroup(serverId, roleId, roleName)

    open suspend fun getDiscordServerRoleMembershipsByGroup(client: AuthenticatedSupabaseClient, externalGroupId: String): List<DiscordServerRoleMembershipEntity> =
        client.getDiscordServerRoleMembershipsByGroup(externalGroupId)

    open suspend fun createDiscordServerRoleMembership(client: AuthenticatedSupabaseClient, externalGroupId: String, groupId: String): DiscordServerRoleMembershipEntity =
        client.createDiscordServerRoleMembership(externalGroupId, groupId)

    open suspend fun deleteDiscordServerRoleMembership(client: AuthenticatedSupabaseClient, id: String): Boolean =
        client.deleteDiscordServerRoleMembership(id)

    open suspend fun getDiscordServerRoleMembershipById(client: AuthenticatedSupabaseClient, id: String): DiscordServerRoleMembershipEntity? =
        client.getDiscordServerRoleMembershipById(id)

    open suspend fun getGoogleGroups(client: AuthenticatedSupabaseClient): List<Pair<ExternalGroupEntity, GoogleOrgGroupEntity>> =
        client.getGoogleGroups()

    open suspend fun registerGoogleGroup(client: AuthenticatedSupabaseClient, domain: String, providerGroupId: String, email: String, name: String): Pair<ExternalGroupEntity, GoogleOrgGroupEntity> =
        client.registerGoogleGroup(domain, providerGroupId, email, name)

    // ── Google Workspace org groups ─────────────────────────────────────────

    open suspend fun getGoogleOrgGroups(client: AuthenticatedSupabaseClient): List<Pair<ExternalGroupEntity, GoogleOrgGroupEntity>> =
        client.getGoogleOrgGroups()

    open suspend fun createGoogleOrgGroup(
        client: AuthenticatedSupabaseClient,
        domain: String,
        name: String
    ): Pair<ExternalGroupEntity, GoogleOrgGroupEntity> = client.createGoogleOrgGroup(domain, name)

    open suspend fun getGoogleOrgMembershipsByGroup(client: AuthenticatedSupabaseClient, externalGroupId: String): List<GoogleOrgMembershipEntity> =
        client.getGoogleOrgMembershipsByGroup(externalGroupId)

    open suspend fun createGoogleOrgMembership(
        client: AuthenticatedSupabaseClient,
        externalGroupId: String,
        groupId: String,
        permission: String
    ): GoogleOrgMembershipEntity = client.createGoogleOrgMembership(externalGroupId, groupId, permission)

    open suspend fun upsertGoogleOrgMembership(
        client: AuthenticatedSupabaseClient,
        externalGroupId: String,
        groupId: String,
        permission: String
    ): GoogleOrgMembershipEntity = client.upsertGoogleOrgMembership(externalGroupId, groupId, permission)

    open suspend fun deleteGoogleOrgMembership(client: AuthenticatedSupabaseClient, id: String): Boolean =
        client.deleteGoogleOrgMembership(id)

    open suspend fun getExternalIdentitiesByProvider(client: AuthenticatedSupabaseClient, provider: String): List<ExternalIdentityEntity> =
        client.getExternalIdentitiesByProviderWithPersons(provider)

    open suspend fun getProviderUsersForGroups(
        client: AuthenticatedSupabaseClient,
        groupIds: List<String>,
        provider: String
    ): List<ExternalIdentityEntity> {
        val members = client.getGroupMembersForGroups(groupIds)
        val personIds = members.map { it.person_id }.distinct()
        return client.getExternalIdentitiesForPersonsAndProvider(personIds, provider)
    }

    open suspend fun inviteAndLinkUser(
        client: AuthenticatedSupabaseClient,
        email: String,
        provider: String,
        externalUserId: String,
        externalUsername: String
    ): Pair<String, ExternalIdentityEntity> {
        val authUserId = client.inviteUserByEmail(email, supabaseService.serviceRoleKey, supabaseService.serviceRoleJwt)
        val person = client.upsertPerson(authUserId = authUserId, email = email)
        val identity = client.upsertExternalIdentity(person.id, provider, externalUserId, externalUsername, verified = true)
        return person.id to identity
    }
}
