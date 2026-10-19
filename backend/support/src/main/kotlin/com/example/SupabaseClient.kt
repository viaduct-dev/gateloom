package com.example

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.user.UserInfo
import io.ktor.client.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.client.call.*
import io.ktor.http.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

@Serializable
data class UserEntity(
    val id: String,
    val email: String,
    val raw_app_meta_data: Map<String, kotlinx.serialization.json.JsonElement>? = null,
    val created_at: String
)

/**
 * Input for setting user admin status RPC call
 */
@Serializable
data class SetUserAdminInput(
    val target_user_id: String,
    val is_admin: Boolean
)

/**
 * Input for searching users RPC call
 */
@Serializable
data class SearchUsersInput(
    val search_query: String
)

/**
 * Input for deleting user RPC call
 */
@Serializable
data class DeleteUserInput(
    val user_id: String
)

/**
 * Request context that can be safely serialized
 * Contains only the user ID, not the authenticated client (which is not serializable)
 */
@Serializable
data class GraphQLRequestContext(
    val userId: String,
    val accessToken: String,
    val isAdmin: Boolean = false
)

/**
 * Auth session response from Supabase GoTrue API
 */
@Serializable
data class AuthSessionResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_in") val expiresIn: Int,
    val user: AuthUserResponse
)

/**
 * User info from Supabase GoTrue API
 */
@Serializable
data class AuthUserResponse(
    val id: String,
    val email: String? = null
)

/**
 * Sign in/up request body
 */
@Serializable
data class AuthCredentials(
    val email: String,
    val password: String
)

/**
 * Refresh token request body
 */
@Serializable
data class RefreshTokenRequest(
    @SerialName("refresh_token") val refreshToken: String
)

open class SupabaseService(
    val supabaseUrl: String,
    val supabaseKey: String,
    private val httpClient: HttpClient,
) {
    // Read at first use (not at construction) so CRaC restore picks up runtime env vars.
    val serviceRoleKey: String get() = System.getenv("SUPABASE_SERVICE_ROLE_KEY") ?: supabaseKey

    // Auth administration requires a JWT-shaped Bearer token. Database GraphQL
    // authenticates opaque service keys through apikey; user JWTs preserve caller RLS.
    val serviceRoleJwt: String get() = System.getenv("SUPABASE_SERVICE_ROLE_JWT") ?: serviceRoleKey
    val publicSupabaseUrl: String get() = System.getenv("SUPABASE_PUBLIC_URL") ?: supabaseUrl
    // Admin client for token verification only
    // Uses the shared HttpClient injected from Koin for connection pooling
    // Lazy-initialized to avoid opening HTTP connections at construction time (CRaC-safe)
    private val adminClient: SupabaseClient by lazy {
        createSupabaseClient(
            supabaseUrl = supabaseUrl,
            supabaseKey = supabaseKey
        ) {
            install(Auth) {
                // Configure Auth module to use longer timeout for token verification
                // This is needed because local Supabase can be slow
            }

            httpEngine = httpClient.engine
        }
    }

    /**
     * Verify a JWT access token with Supabase Auth
     * Returns the user info if valid, throws exception if invalid
     */
    open suspend fun verifyToken(accessToken: String): UserInfo {
        // Use the admin client to verify the token by fetching user info
        // This makes a request to Supabase Auth to validate the JWT
        val response = adminClient.auth.retrieveUser(accessToken)
        return response
    }

    /**
     * Create an authenticated Supabase client for a specific user
     * This client will use the user's JWT token, enabling RLS policies
     */
    /**
     * Create a service-role client for background workers that need to bypass RLS.
     * Returns null if SUPABASE_SERVICE_ROLE_KEY is not set.
     */
    fun createServiceClient(sharedHttpClient: HttpClient): AuthenticatedSupabaseClient? {
        if (serviceRoleKey == supabaseKey) return null  // SUPABASE_SERVICE_ROLE_KEY not set or equals anon key
        return AuthenticatedSupabaseClient(
            httpClient = sharedHttpClient,
            accessToken = serviceRoleKey,
            supabaseUrl = supabaseUrl,
            supabaseKey = serviceRoleKey,  // service role key as apikey — bypasses RLS
        )
    }

    fun createAuthenticatedClient(userAccessToken: String, sharedHttpClient: HttpClient): AuthenticatedSupabaseClient {
        return AuthenticatedSupabaseClient(
            sharedHttpClient,
            userAccessToken,
            supabaseUrl,
            supabaseKey,
        )
    }

    /**
     * Helper function to extract authenticated client from request context
     * This should be called by resolvers to get a client for database operations
     * Uses the shared HttpClient for connection pooling
     */
    open fun getAuthenticatedClient(requestContext: Any?): AuthenticatedSupabaseClient {
        val context = requestContext as? GraphQLRequestContext
            ?: throw IllegalArgumentException("Authentication required: invalid or missing request context")

        // Use the shared HttpClient injected via constructor
        return createAuthenticatedClient(context.accessToken, httpClient)
    }

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Sign in with email and password.
     * Calls Supabase GoTrue API directly.
     */
    suspend fun signIn(email: String, password: String): AuthSessionResponse {
        val response: HttpResponse = httpClient.post("$supabaseUrl/auth/v1/token?grant_type=password") {
            header("apikey", supabaseKey)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(AuthCredentials.serializer(), AuthCredentials(email, password)))
        }

        if (response.status != HttpStatusCode.OK) {
            val errorBody = response.bodyAsText()
            throw IllegalArgumentException("Authentication failed: $errorBody")
        }

        return json.decodeFromString(AuthSessionResponse.serializer(), response.bodyAsText())
    }

    /**
     * Sign up with email and password.
     * Calls Supabase GoTrue API directly.
     */
    suspend fun signUp(email: String, password: String): AuthSessionResponse {
        val response: HttpResponse = httpClient.post("$supabaseUrl/auth/v1/signup") {
            header("apikey", supabaseKey)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(AuthCredentials.serializer(), AuthCredentials(email, password)))
        }

        if (response.status != HttpStatusCode.OK) {
            val errorBody = response.bodyAsText()
            throw IllegalArgumentException("Sign up failed: $errorBody")
        }

        return json.decodeFromString(AuthSessionResponse.serializer(), response.bodyAsText())
    }

    /**
     * Refresh an access token using a refresh token.
     * Calls Supabase GoTrue API directly.
     */
    suspend fun refreshToken(refreshToken: String): AuthSessionResponse {
        val response: HttpResponse = httpClient.post("$supabaseUrl/auth/v1/token?grant_type=refresh_token") {
            header("apikey", supabaseKey)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(RefreshTokenRequest.serializer(), RefreshTokenRequest(refreshToken)))
        }

        if (response.status != HttpStatusCode.OK) {
            val errorBody = response.bodyAsText()
            throw IllegalArgumentException("Token refresh failed: $errorBody")
        }

        return json.decodeFromString(AuthSessionResponse.serializer(), response.bodyAsText())
    }
}

class AuthenticatedSupabaseClient internal constructor(
    private val httpClient: HttpClient,
    private val accessToken: String,
    private val supabaseUrl: String,
    private val supabaseKey: String,
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val records = com.example.persistence.ModulePersistence(httpClient, "$supabaseUrl/rest/v1/rpc/gateloom_graphql", accessToken, supabaseKey)

    /**
     * Set a user's admin status
     * Calls the set_user_admin PostgreSQL function
     * Only admins can call this (enforced by the database function)
     */
    suspend fun callSetUserAdmin(userId: String, isAdmin: Boolean) {
        val input = SetUserAdminInput(target_user_id = userId, is_admin = isAdmin)
        records.function("storageSetUserAdmin", json.parseToJsonElement(json.encodeToString(SetUserAdminInput.serializer(), input)).jsonObject)
    }

    /**
     * Get a user by ID
     * Available to all authenticated users
     */
    suspend fun getUserById(userId: String): UserEntity? {
        val response = records.function("storageGetUserById", json.parseToJsonElement("""{"user_id":"$userId"}""").jsonObject)
        val jsonString = response.toString()
        // The RPC function returns a single user or empty array
        val users = json.decodeFromString<List<UserEntity>>(jsonString)
        return users.firstOrNull()
    }

    /**
     * Get all users in the system
     * Only admins can call this
     */
    suspend fun getAllUsers(): List<UserEntity> {
        val response = records.function("storageGetAllUsers")
        val jsonString = response.toString()
        return json.decodeFromString(jsonString)
    }

    /**
     * Search for users by email
     * Available to all authenticated users
     */
    suspend fun searchUsers(query: String): List<UserEntity> {
        val input = SearchUsersInput(search_query = query)
        val response = records.function("storageSearchUsers", json.parseToJsonElement(json.encodeToString(SearchUsersInput.serializer(), input)).jsonObject)
        val jsonString = response.toString()
        return json.decodeFromString(jsonString)
    }

    /**
     * Delete a user from the system
     * Only admins can call this
     */
    suspend fun deleteUser(userId: String): Boolean {
        val input = DeleteUserInput(user_id = userId)
        records.function("storageDeleteUser", json.parseToJsonElement(json.encodeToString(DeleteUserInput.serializer(), input)).jsonObject)
        return true
    }

    suspend fun getGroups(): List<com.example.services.CheckboxGroupEntity> {
        val response = records.select("Group")
        return json.decodeFromString(response.toString())
    }

    suspend fun getVisibleGroupIds(): Set<String> {
        val response = records.select("Group") {
            fields("_uuid_id")
        }
        return json.decodeFromString<List<Map<String, String>>>(response.toString())
            .mapNotNull { it["_uuid_id"] }
            .toSet()
    }

    suspend fun getGroupById(groupId: String): com.example.services.CheckboxGroupEntity? {
        val response = records.select("Group") {
            eq("_uuid_id", "$groupId")
        }
        return json.decodeFromString<List<com.example.services.CheckboxGroupEntity>>(response.toString()).firstOrNull()
    }

    /**
     * Create a new group
     */
    suspend fun createGroup(
        name: String,
        description: String?,
        createdBy: String
    ): com.example.services.CheckboxGroupEntity {
        val input = com.example.services.CreateGroupInput(
            name = name,
            description = description,
            created_by = createdBy
        )
        val response = records.insert("Group") {
            values(json.encodeToString(com.example.services.CreateGroupInput.serializer(), input))
        }
        val jsonString = response.toString()
        val groups = json.decodeFromString<List<com.example.services.CheckboxGroupEntity>>(jsonString)
        return groups.first()
    }

    /**
     * Get all members of a group
     */
    suspend fun getGroupMembers(groupId: String): List<com.example.services.GroupMemberEntity> {
        val response = records.select("GroupMember") {
            eq("group_id", "$groupId")
        }
        val jsonString = response.toString()
        return json.decodeFromString(jsonString)
    }

    suspend fun getGroupMemberById(memberId: String): com.example.services.GroupMemberEntity? {
        val response = records.select("GroupMember") {
            eq("_uuid_id", "$memberId")
        }
        return json.decodeFromString<List<com.example.services.GroupMemberEntity>>(response.toString()).firstOrNull()
    }

    suspend fun getGroupMembersForGroups(groupIds: List<String>): List<com.example.services.GroupMemberEntity> {
        if (groupIds.isEmpty()) return emptyList()
        val response = records.select("GroupMember") {
            oneOf("group_id", groupIds)
        }
        return json.decodeFromString(response.toString())
    }

    suspend fun getGroupMembershipsForPerson(personId: String): List<com.example.services.GroupMemberEntity> {
        val response = records.select("GroupMember") {
            eq("person_id", "$personId")
        }
        return json.decodeFromString(response.toString())
    }

    /**
     * Hard-delete a group and its schema-owned dependent rows. Foreign-key
     * actions provide the transaction boundary in the database.
     */
    suspend fun deleteGroupAndDependencies(groupId: String) {
        // Provider memberships are owned by the group and are deleted by the
        // database's FK actions. Keep the external cleanup jobs separate: they
        // describe work for the provider API, not relational ownership.
        val response = records.delete("Group") {
            eq("_uuid_id", "$groupId")
        }
    }

    suspend fun addGroupMember(groupId: String, personId: String): com.example.services.GroupMemberEntity {
        val input = com.example.services.AddMemberInput(group_id = groupId, person_id = personId)
        val response = records.insert("GroupMember") {
            values(json.encodeToString(com.example.services.AddMemberInput.serializer(), input))
        }
        return json.decodeFromString<List<com.example.services.GroupMemberEntity>>(response.toString()).first()
    }

    suspend fun removeGroupMember(groupId: String, personId: String): Boolean {
        records.delete("GroupMember") {
            eq("group_id", "$groupId")
            eq("person_id", "$personId")
        }
        return true
    }

    suspend fun getPersonsByAuthUserId(authUserIds: List<String>): List<com.example.services.PersonEntity> {
        if (authUserIds.isEmpty()) return emptyList()
        val response = records.select("Person") {
            oneOf("auth_user_id", authUserIds)
        }
        return json.decodeFromString(response.toString())
    }

    suspend fun getPersonById(personId: String): com.example.services.PersonEntity? {
        val response = records.select("Person") {
            eq("_uuid_id", "$personId")
        }
        return json.decodeFromString<List<com.example.services.PersonEntity>>(response.toString()).firstOrNull()
    }

    suspend fun getPersonsByIds(personIds: List<String>): List<com.example.services.PersonEntity> {
        if (personIds.isEmpty()) return emptyList()
        val response = records.select("Person") {
            oneOf("_uuid_id", personIds)
        }
        return json.decodeFromString(response.toString())
    }

    suspend fun upsertPerson(
        authUserId: String? = null,
        displayName: String? = null,
        email: String? = null,
    ): com.example.services.PersonEntity {
        val fields = buildString {
            append("{")
            if (authUserId != null) append("\"auth_user_id\":\"$authUserId\",")
            if (displayName != null) append("\"display_name\":${json.encodeToString(displayName)},")
            if (email != null) append("\"email\":${json.encodeToString(email)},")
            if (endsWith(",")) deleteCharAt(length - 1)
            append("}")
        }
        val result = records.function("storageUpsertPerson", json.parseToJsonElement(fields).jsonObject)
        return json.decodeFromString(result.toString())
    }

    suspend fun upsertPersonByEmail(email: String, displayName: String): com.example.services.PersonEntity {
        // Check if a person already exists for this email
        val existing = records.select("Person") {
            eq("email", "$email")
            limit = 1
        }
        val existingList = json.decodeFromString<List<com.example.services.PersonEntity>>(existing.toString())
        if (existingList.isNotEmpty()) {
            // Update display_name if provided

            val patch = records.update("Person") {
                eq("_uuid_id", "${existingList.first().id}")
                values("""{"display_name":${json.encodeToString(displayName)}}""")
            }
            return json.decodeFromString<List<com.example.services.PersonEntity>>(patch.toString()).first()
        }
        val body = """{"display_name":${json.encodeToString(displayName)},"email":${json.encodeToString(email)}}"""
        val response = records.insert("Person") {
            values(body)
        }
        return json.decodeFromString<List<com.example.services.PersonEntity>>(response.toString()).first()
    }

    suspend fun createPerson(displayName: String, email: String?): com.example.services.PersonEntity {
        val body = buildString {
            append("{\"display_name\":${json.encodeToString(displayName)}")
            if (email != null) append(",\"email\":${json.encodeToString(email)}")
            append("}")
        }
        val response = records.insert("Person") {
            values(body)
        }
        return json.decodeFromString<List<com.example.services.PersonEntity>>(response.toString()).first()
    }

    suspend fun updatePerson(personId: String, displayName: String, email: String?): com.example.services.PersonEntity {
        val body = buildString {
            append("{\"display_name\":${json.encodeToString(displayName)}")
            if (email != null) append(",\"email\":${json.encodeToString(email)}")
            else append(",\"email\":null")
            append("}")
        }
        val response = records.update("Person") {
            eq("_uuid_id", "$personId")
            values(body)
        }
        return json.decodeFromString<List<com.example.services.PersonEntity>>(response.toString()).first()
    }

    suspend fun deletePerson(personId: String): Boolean {
        // Dependent rows (group_members, external_identities, onboarding_requests)
        // are handled by ON DELETE CASCADE on their person_id FK.
        records.delete("Person") {
            eq("_uuid_id", "$personId")
        }
        return true
    }

    suspend fun removeExternalIdentity(identityId: String): Boolean {
        records.delete("ExternalIdentity") {
            eq("_uuid_id", "$identityId")
        }
        return true
    }

    suspend fun getAllPersons(): List<com.example.services.PersonEntity> {
        val response = records.select("Person") {
            order("created_at", ascending = true)
        }
        return json.decodeFromString(response.toString())
    }

    suspend fun linkPersonToAuthUser(personId: String, authUserId: String): com.example.services.PersonEntity {
        val response = records.update("Person") {
            eq("_uuid_id", "$personId")
            values("""{"auth_user_id":"$authUserId"}""")
        }
        return json.decodeFromString<List<com.example.services.PersonEntity>>(response.toString()).first()
    }

    suspend fun mergePersons(targetPersonId: String, sourcePersonId: String): Boolean {
        val result = records.function("storageMergePersons", json.parseToJsonElement(
            """{"target":"$targetPersonId","source":"$sourcePersonId"}"""
        ).jsonObject)
        return json.decodeFromString(result.toString())
    }

    suspend fun updateGroupStatus(groupId: String, status: String): com.example.services.CheckboxGroupEntity {
        val response = records.update("Group") {
            eq("_uuid_id", "$groupId")
            values("""{"status":"$status"}""")
        }
        return json.decodeFromString<List<com.example.services.CheckboxGroupEntity>>(response.toString()).first()
    }

    suspend fun updateGroup(groupId: String, name: String, description: String?): com.example.services.CheckboxGroupEntity {
        val body = buildString {
            append("{\"name\":${json.encodeToString(name)}")
            if (description != null) append(",\"description\":${json.encodeToString(description)}")
            else append(",\"description\":null")
            append("}")
        }
        val response = records.update("Group") {
            eq("_uuid_id", "$groupId")
            values(body)
        }
        return json.decodeFromString<List<com.example.services.CheckboxGroupEntity>>(response.toString()).first()
    }

    // -------------------------------------------------------------------------
    // ViaAccess: ExternalGroups (formerly "assets")
    // -------------------------------------------------------------------------

    suspend fun getExternalGroups(tenantName: String? = null): List<com.example.services.ExternalGroupEntity> {
        val response = records.select("ExternalGroup") {
            order("created_at", ascending = true)
            if (tenantName != null) eq("tenant_name", "$tenantName")
        }
        return json.decodeFromString(response.toString())
    }

    suspend fun getExternalGroupById(id: String): com.example.services.ExternalGroupEntity? {
        val response = records.select("ExternalGroup") {
            eq("_uuid_id", "$id")
        }
        return json.decodeFromString<List<com.example.services.ExternalGroupEntity>>(response.toString()).firstOrNull()
    }

    suspend fun createExternalGroup(
        groupType: String,
        tenantName: String,
        externalId: String,
        name: String
    ): com.example.services.ExternalGroupEntity {
        val response = records.insert("ExternalGroup") {
            values(json.encodeToString(mapOf("group_type" to groupType, "tenant_name" to tenantName, "external_id" to externalId, "name" to name)))
        }
        return json.decodeFromString<List<com.example.services.ExternalGroupEntity>>(response.toString()).first()
    }

    suspend fun deleteExternalGroup(id: String) {
        records.delete("ExternalGroup") {
            eq("_uuid_id", "$id")
        }
    }

    suspend fun setExternalGroupRequestable(id: String, requestable: Boolean): com.example.services.ExternalGroupEntity {
        val response = records.update("ExternalGroup") {
            eq("_uuid_id", "$id")
            values("""{"requestable":$requestable}""")
        }
        return json.decodeFromString<List<com.example.services.ExternalGroupEntity>>(response.toString()).first()
    }

    suspend fun insertAuditEvent(actorId: String, eventType: String, targetType: String, targetId: String, after: String? = null) {
        val afterJson = if (after != null) json.encodeToString(after) else "null"
        records.insert("AuditEvent") {
            values("""{"actor_id":"$actorId","event_type":"$eventType","target_type":"$targetType","target_id":"$targetId","after":$afterJson}""")
        }
    }

    // -------------------------------------------------------------------------
    // ViaAccess: TenantAssets
    // -------------------------------------------------------------------------

    suspend fun getTenantAssets(): List<com.example.services.TenantAssetEntity> {
        val response = records.select("TenantAsset")
        return json.decodeFromString(response.toString())
    }

    suspend fun getTenantAssetByName(tenantName: String): com.example.services.TenantAssetEntity? {
        val response = records.select("TenantAsset") {
            eq("tenant_name", "$tenantName")
        }
        return json.decodeFromString<List<com.example.services.TenantAssetEntity>>(response.toString()).firstOrNull()
    }

    suspend fun getTenantAssetById(id: String): com.example.services.TenantAssetEntity? {
        val response = records.select("TenantAsset") {
            eq("_uuid_id", "$id")
        }
        return json.decodeFromString<List<com.example.services.TenantAssetEntity>>(response.toString()).firstOrNull()
    }

    suspend fun getTenantAssetPolicies(tenantAssetId: String): List<com.example.services.TenantAssetPolicyEntity> {
        val response = records.select("TenantAssetPolicy") {
            eq("tenant_asset_id", "$tenantAssetId")
        }
        return json.decodeFromString(response.toString())
    }

    suspend fun getTenantAssetPolicyById(id: String): com.example.services.TenantAssetPolicyEntity? {
        val response = records.select("TenantAssetPolicy") {
            eq("_uuid_id", "$id")
        }
        return json.decodeFromString<List<com.example.services.TenantAssetPolicyEntity>>(response.toString()).firstOrNull()
    }

    suspend fun userHasTenantAccess(userId: String, tenantName: String): Boolean {
        val tenantAsset = getTenantAssetByName(tenantName) ?: return false
        val policies = getTenantAssetPolicies(tenantAsset.id)
        if (policies.isEmpty()) return false
        val groupIds = policies.map { it.group_id }
        val members = getGroupMembersForGroups(groupIds)
        val persons = getPersonsByAuthUserId(listOf(userId))
        val personIds = persons.map { it.id }.toSet()
        return members.any { it.person_id in personIds }
    }

    suspend fun getUserTenantNames(userId: String): Set<String> {
        val nonDefaultTenants = getTenantAssets().filter { it.tenant_name != "default" }
        if (nonDefaultTenants.isEmpty()) return emptySet()
        val allPolicies = nonDefaultTenants.flatMap { getTenantAssetPolicies(it.id) }
        if (allPolicies.isEmpty()) return emptySet()
        val members = getGroupMembersForGroups(allPolicies.map { it.group_id }.distinct())
        val persons = getPersonsByAuthUserId(listOf(userId))
        val personIds = persons.map { it.id }.toSet()
        val userGroupIds = members.filter { it.person_id in personIds }.map { it.group_id }.toSet()
        val accessibleTenantAssetIds = allPolicies.filter { it.group_id in userGroupIds }.map { it.tenant_asset_id }.toSet()
        return nonDefaultTenants.filter { it.id in accessibleTenantAssetIds }.map { it.tenant_name }.toSet()
    }

    suspend fun createTenantAssetPolicy(
        tenantAssetId: String,
        groupId: String,
        permission: String
    ): com.example.services.TenantAssetPolicyEntity {
        val response = records.insert("TenantAssetPolicy") {
            values("""{"tenant_asset_id":"$tenantAssetId","group_id":"$groupId","permission":"$permission"}""")
        }
        return json.decodeFromString<List<com.example.services.TenantAssetPolicyEntity>>(response.toString()).first()
    }

    suspend fun deleteTenantAssetPolicy(id: String): Boolean {
        records.delete("TenantAssetPolicy") {
            eq("_uuid_id", "$id")
        }
        return true
    }

    private suspend fun updateExternalGroupAccess(id: String, body: String) {
        records.update("ExternalGroupAccess") {
            eq("_uuid_id", "$id")
            values(body)
        }
    }

    private suspend fun updateExternalGroupAccessesForExternalGroup(externalGroupId: String, body: String) {
        records.update("ExternalGroupAccess") {
            eq("external_group_id", "$externalGroupId")
            values(body)
        }
    }

    // -------------------------------------------------------------------------
    // ViaAccess: GitHub team groups and memberships
    // -------------------------------------------------------------------------

    suspend fun getGitHubTeamGroups(): List<Pair<com.example.services.ExternalGroupEntity, com.example.services.GitHubTeamGroupEntity>> {
        val groups = getExternalGroups("github").filter { it.group_type == "GITHUB_TEAM" }
        return groups.mapNotNull { group ->
            val response = records.select("GitHubTeamGroup") {
                eq("id", "${group.id}")
            }
            val detail = json.decodeFromString<List<com.example.services.GitHubTeamGroupEntity>>(response.toString()).firstOrNull()
            detail?.let { group to it }
        }
    }

    suspend fun createGitHubTeamGroup(org: String, slug: String, name: String): Pair<com.example.services.ExternalGroupEntity, com.example.services.GitHubTeamGroupEntity> {
        val externalId = "$org/$slug"
        val group = createExternalGroup("GITHUB_TEAM", "github", externalId, name)
        val response = records.insert("GitHubTeamGroup") {
            values("""{"id":"${group.id}","org":"$org","slug":"$slug"}""")
        }
        val detail = json.decodeFromString<List<com.example.services.GitHubTeamGroupEntity>>(response.toString()).first()
        return group to detail
    }

    suspend fun getGitHubOrgGroups(): List<Pair<com.example.services.ExternalGroupEntity, com.example.services.GitHubOrgGroupEntity>> {
        val groups = getExternalGroups("github").filter { it.group_type == "GITHUB_ORG" }
        return groups.mapNotNull { group ->
            val response = records.select("GitHubOrgGroup") {
                eq("id", "${group.id}")
            }
            val detail = json.decodeFromString<List<com.example.services.GitHubOrgGroupEntity>>(response.toString()).firstOrNull()
            detail?.let { group to it }
        }
    }

    suspend fun createGitHubOrgGroup(org: String, name: String): Pair<com.example.services.ExternalGroupEntity, com.example.services.GitHubOrgGroupEntity> {
        val group = createExternalGroup("GITHUB_ORG", "github", org, name)
        val response = records.insert("GitHubOrgGroup") {
            values("""{"id":"${group.id}","org":${json.encodeToString(org)}}""")
        }
        val detail = json.decodeFromString<List<com.example.services.GitHubOrgGroupEntity>>(response.toString()).first()
        return group to detail
    }

    suspend fun getGitHubTeamMembershipsByGroup(externalGroupId: String): List<com.example.services.GitHubTeamMembershipEntity> {
        val response = records.select("GitHubTeamMembership") {
            eq("external_group_id", "$externalGroupId")
        }
        return json.decodeFromString(response.toString())
    }

    suspend fun createGitHubTeamMembership(externalGroupId: String, groupId: String, permission: String): com.example.services.GitHubTeamMembershipEntity {
        val policyResponse = records.insert("ExternalGroupAccess") {
            values("""{"policy_type":"GITHUB_TEAM","group_id":"$groupId","external_group_id":"$externalGroupId","permission":"$permission","sync_status":"PENDING"}""")
        }
        val policyId = json.decodeFromString<List<com.example.services.ExternalGroupAccessEntity>>(policyResponse.toString()).first().id

        val response = records.insert("GitHubTeamMembership") {
            values("""{"id":"$policyId","external_group_id":"$externalGroupId","group_id":"$groupId","permission":"$permission"}""")
        }
        return json.decodeFromString<List<com.example.services.GitHubTeamMembershipEntity>>(response.toString()).first()
    }

    suspend fun upsertGitHubTeamMembership(externalGroupId: String, groupId: String, permission: String): com.example.services.GitHubTeamMembershipEntity {
        val existing = getGitHubTeamMembershipsByGroup(externalGroupId).firstOrNull { it.group_id == groupId }
        if (existing != null) {
            val response = records.update("GitHubTeamMembership") {
                eq("id", "${existing.id}")
                values("""{"permission":"$permission"}""")
            }
            updateExternalGroupAccess(existing.id, """{"permission":"$permission"}""")
            return json.decodeFromString<List<com.example.services.GitHubTeamMembershipEntity>>(response.toString())
                .firstOrNull() ?: existing.copy(permission = permission)
        }
        return createGitHubTeamMembership(externalGroupId, groupId, permission)
    }

    suspend fun deleteGitHubTeamMembership(id: String): Boolean {
        records.delete("ExternalGroupAccess") {
            eq("_uuid_id", "$id")
        }
        return true
    }

    // -------------------------------------------------------------------------
    // ViaAccess: Asana project groups and memberships
    // -------------------------------------------------------------------------

    suspend fun getAsanaProjectGroups(): List<Pair<com.example.services.ExternalGroupEntity, com.example.services.AsanaProjectGroupEntity>> {
        val groups = getExternalGroups("asana").filter { it.group_type == "ASANA_PROJECT" }
        return groups.mapNotNull { group ->
            val response = records.select("AsanaProjectGroup") {
                eq("id", "${group.id}")
            }
            val detail = json.decodeFromString<List<com.example.services.AsanaProjectGroupEntity>>(response.toString()).firstOrNull()
            detail?.let { group to it }
        }
    }

    suspend fun getAsanaProjectGroupById(id: String): Pair<com.example.services.ExternalGroupEntity, com.example.services.AsanaProjectGroupEntity>? {
        val group = getExternalGroupById(id) ?: return null
        val response = records.select("AsanaProjectGroup") {
            eq("id", "$id")
        }
        val detail = json.decodeFromString<List<com.example.services.AsanaProjectGroupEntity>>(response.toString()).firstOrNull()
            ?: return null
        return group to detail
    }

    suspend fun createAsanaProjectGroup(gid: String, name: String): Pair<com.example.services.ExternalGroupEntity, com.example.services.AsanaProjectGroupEntity> {
        val group = createExternalGroup("ASANA_PROJECT", "asana", gid, name)
        val response = records.insert("AsanaProjectGroup") {
            values("""{"id":"${group.id}","gid":"$gid"}""")
        }
        val detail = json.decodeFromString<List<com.example.services.AsanaProjectGroupEntity>>(response.toString()).first()
        return group to detail
    }

    suspend fun getAsanaProjectMembershipsByGroup(externalGroupId: String): List<com.example.services.AsanaProjectMembershipEntity> {
        val response = records.select("AsanaProjectMembership") {
            eq("external_group_id", "$externalGroupId")
        }
        return json.decodeFromString(response.toString())
    }

    suspend fun createAsanaProjectMembership(externalGroupId: String, groupId: String, permission: String): com.example.services.AsanaProjectMembershipEntity {
        val policyResponse = records.insert("ExternalGroupAccess") {
            values("""{"policy_type":"ASANA_PROJECT","group_id":"$groupId","external_group_id":"$externalGroupId","permission":"$permission","sync_status":"PENDING"}""")
        }
        val policyId = json.decodeFromString<List<com.example.services.ExternalGroupAccessEntity>>(policyResponse.toString()).first().id

        val response = records.insert("AsanaProjectMembership") {
            values("""{"id":"$policyId","external_group_id":"$externalGroupId","group_id":"$groupId","permission":"$permission"}""")
        }
        return json.decodeFromString<List<com.example.services.AsanaProjectMembershipEntity>>(response.toString()).first()
    }

    suspend fun upsertAsanaProjectMembership(externalGroupId: String, groupId: String, permission: String): com.example.services.AsanaProjectMembershipEntity {
        val existing = getAsanaProjectMembershipsByGroup(externalGroupId).firstOrNull { it.group_id == groupId }
        if (existing != null) {
            val response = records.update("AsanaProjectMembership") {
                eq("id", "${existing.id}")
                values("""{"permission":"$permission"}""")
            }
            updateExternalGroupAccess(existing.id, """{"permission":"$permission"}""")
            return json.decodeFromString<List<com.example.services.AsanaProjectMembershipEntity>>(response.toString()).first()
        }
        return createAsanaProjectMembership(externalGroupId, groupId, permission)
    }

    suspend fun deleteAsanaProjectMembership(id: String): Boolean {
        records.delete("ExternalGroupAccess") {
            eq("_uuid_id", "$id")
        }
        return true
    }

    // -------------------------------------------------------------------------
    // ViaAccess: Discord server groups and memberships
    // -------------------------------------------------------------------------

    suspend fun getDiscordOrgGroups(): List<Pair<com.example.services.ExternalGroupEntity, com.example.services.DiscordOrgGroupEntity>> {
        val groups = getExternalGroups("discord").filter { it.group_type == "DISCORD_ORG" }
        return groups.mapNotNull { group ->
            val response = records.select("DiscordOrgGroup") {
                eq("id", "${group.id}")
            }
            val detail = json.decodeFromString<List<com.example.services.DiscordOrgGroupEntity>>(response.toString()).firstOrNull()
            detail?.let { group to it }
        }
    }

    suspend fun createDiscordOrgGroup(guildId: String, guildName: String): Pair<com.example.services.ExternalGroupEntity, com.example.services.DiscordOrgGroupEntity> {
        val group = createExternalGroup("DISCORD_ORG", "discord", guildId, guildName)
        val response = records.insert("DiscordOrgGroup") {
            values("""{"id":"${group.id}","guild_id":${json.encodeToString(guildId)},"guild_name":${json.encodeToString(guildName)}}""")
        }
        val detail = json.decodeFromString<List<com.example.services.DiscordOrgGroupEntity>>(response.toString()).first()
        return group to detail
    }

    suspend fun getDiscordOrgMembershipsByGroup(externalGroupId: String): List<com.example.services.DiscordOrgMembershipEntity> {
        val response = records.select("DiscordOrgMembership") {
            eq("external_group_id", "$externalGroupId")
        }
        return json.decodeFromString(response.toString())
    }

    suspend fun createDiscordOrgMembership(externalGroupId: String, groupId: String, permission: String): com.example.services.DiscordOrgMembershipEntity {
        val policyResponse = records.insert("ExternalGroupAccess") {
            values("""{"policy_type":"DISCORD_ORG","group_id":"$groupId","external_group_id":"$externalGroupId","permission":"$permission","sync_status":"PENDING"}""")
        }
        val policyId = json.decodeFromString<List<com.example.services.ExternalGroupAccessEntity>>(policyResponse.toString()).first().id

        val response = records.insert("DiscordOrgMembership") {
            values("""{"id":"$policyId","external_group_id":"$externalGroupId","group_id":"$groupId","permission":"$permission"}""")
        }
        return json.decodeFromString<List<com.example.services.DiscordOrgMembershipEntity>>(response.toString()).first()
    }

    suspend fun upsertDiscordOrgMembership(externalGroupId: String, groupId: String, permission: String): com.example.services.DiscordOrgMembershipEntity {
        val existing = getDiscordOrgMembershipsByGroup(externalGroupId).firstOrNull { it.group_id == groupId }
        if (existing != null) {
            updateExternalGroupAccess(existing.id, """{"permission":"$permission"}""")
            return existing.copy(permission = permission)
        }
        return createDiscordOrgMembership(externalGroupId, groupId, permission)
    }

    suspend fun deleteDiscordOrgMembership(id: String): Boolean {
        records.delete("ExternalGroupAccess") {
            eq("_uuid_id", "$id")
        }
        return true
    }

    suspend fun getDiscordOrgMembershipById(id: String): com.example.services.DiscordOrgMembershipEntity? {
        val response = records.select("DiscordOrgMembership") {
            eq("id", "$id")
        }
        return json.decodeFromString<List<com.example.services.DiscordOrgMembershipEntity>>(response.toString()).firstOrNull()
    }

    suspend fun updateDiscordMembershipSyncStatus(externalGroupId: String, syncStatus: String) {
        records.update("DiscordOrgMembership") {
            eq("external_group_id", "$externalGroupId")
            values("""{"sync_status":"$syncStatus"}""")
        }
        updateExternalGroupAccessesForExternalGroup(externalGroupId, """{"sync_status":"$syncStatus"}""")
    }

    // ── Discord server roles ────────────────────────────────────────────────────

    suspend fun getDiscordServerRoleGroups(): List<Pair<com.example.services.ExternalGroupEntity, com.example.services.DiscordServerRoleGroupEntity>> {
        val groups = getExternalGroups("discord").filter { it.group_type == "DISCORD_SERVER_ROLE" }
        return groups.mapNotNull { group ->
            val response = records.select("DiscordServerRoleGroup") {
                eq("external_group_id", "${group.id}")
            }
            val detail = json.decodeFromString<List<com.example.services.DiscordServerRoleGroupEntity>>(response.toString()).firstOrNull()
            detail?.let { group to it }
        }
    }

    /** Looks up a Discord role group by the id of the ExternalGroup it backs (not its own row id). */
    suspend fun getDiscordServerRoleGroupById(externalGroupId: String): com.example.services.DiscordServerRoleGroupEntity? {
        val response = records.select("DiscordServerRoleGroup") {
            eq("external_group_id", "$externalGroupId")
            limit = 1
        }
        return json.decodeFromString<List<com.example.services.DiscordServerRoleGroupEntity>>(response.toString()).firstOrNull()
    }

    suspend fun getDiscordServerRoleGroupsByServer(serverId: String): List<Pair<com.example.services.ExternalGroupEntity, com.example.services.DiscordServerRoleGroupEntity>> {
        val response = records.select("DiscordServerRoleGroup") {
            eq("server_id", "$serverId")
        }
        val details = json.decodeFromString<List<com.example.services.DiscordServerRoleGroupEntity>>(response.toString())
        return details.mapNotNull { detail ->
            val group = getExternalGroupById(detail.external_group_id)
            group?.let { it to detail }
        }
    }

    suspend fun createDiscordServerRoleGroup(serverId: String, roleId: String, roleName: String): Pair<com.example.services.ExternalGroupEntity, com.example.services.DiscordServerRoleGroupEntity> {
        val group = createExternalGroup("DISCORD_SERVER_ROLE", "discord", roleId, roleName)
        val response = records.insert("DiscordServerRoleGroup") {
            values("""{"external_group_id":"${group.id}","server_id":${json.encodeToString(serverId)},"role_id":${json.encodeToString(roleId)},"role_name":${json.encodeToString(roleName)}}""")
        }
        val detail = json.decodeFromString<List<com.example.services.DiscordServerRoleGroupEntity>>(response.toString()).first()
        return group to detail
    }

    suspend fun getDiscordServerRoleMembershipsByGroup(externalGroupId: String): List<com.example.services.DiscordServerRoleMembershipEntity> {
        val response = records.select("DiscordServerRoleMembership") {
            eq("external_group_id", "$externalGroupId")
        }
        return json.decodeFromString(response.toString())
    }

    suspend fun getDiscordServerRoleMembershipById(id: String): com.example.services.DiscordServerRoleMembershipEntity? {
        val response = records.select("DiscordServerRoleMembership") {
            eq("id", "$id")
        }
        return json.decodeFromString<List<com.example.services.DiscordServerRoleMembershipEntity>>(response.toString()).firstOrNull()
    }

    suspend fun createDiscordServerRoleMembership(externalGroupId: String, groupId: String): com.example.services.DiscordServerRoleMembershipEntity {
        val policyResponse = records.insert("ExternalGroupAccess") {
            values("""{"policy_type":"DISCORD_SERVER_ROLE","group_id":"$groupId","external_group_id":"$externalGroupId","permission":"MEMBER","sync_status":"PENDING"}""")
        }
        val policyId = json.decodeFromString<List<com.example.services.ExternalGroupAccessEntity>>(policyResponse.toString()).first().id
        val response = records.insert("DiscordServerRoleMembership") {
            values("""{"id":"$policyId","external_group_id":"$externalGroupId","group_id":"$groupId","permission":"MEMBER"}""")
        }
        return json.decodeFromString<List<com.example.services.DiscordServerRoleMembershipEntity>>(response.toString()).first()
    }

    suspend fun deleteDiscordServerRoleMembership(id: String): Boolean {
        records.delete("ExternalGroupAccess") {
            eq("_uuid_id", "$id")
        }
        return true
    }

    suspend fun updateDiscordServerRoleMembershipSyncStatus(externalGroupId: String, syncStatus: String) {
        records.update("DiscordServerRoleMembership") {
            eq("external_group_id", "$externalGroupId")
            values("""{"sync_status":"$syncStatus"}""")
        }
        updateExternalGroupAccessesForExternalGroup(externalGroupId, """{"sync_status":"$syncStatus"}""")
    }

    // -------------------------------------------------------------------------
    // ViaAccess: Google Workspace org groups and memberships
    // -------------------------------------------------------------------------

    suspend fun getGoogleOrgGroups(): List<Pair<com.example.services.ExternalGroupEntity, com.example.services.GoogleOrgGroupEntity>> =
        getGoogleTargets("GOOGLE_ORG")

    suspend fun getGoogleGroups(): List<Pair<com.example.services.ExternalGroupEntity, com.example.services.GoogleOrgGroupEntity>> =
        getGoogleTargets("GOOGLE_GROUP")

    private suspend fun getGoogleTargets(groupType: String): List<Pair<com.example.services.ExternalGroupEntity, com.example.services.GoogleOrgGroupEntity>> {
        val groups = getExternalGroups("google").filter { it.group_type == groupType }
        return groups.mapNotNull { group ->
            val response = records.select("GoogleOrgGroup") {
                eq("id", "${group.id}")
            }
            val detail = json.decodeFromString<List<com.example.services.GoogleOrgGroupEntity>>(response.toString()).firstOrNull()
            detail?.let { group to it }
        }
    }

    suspend fun createGoogleOrgGroup(domain: String, name: String): Pair<com.example.services.ExternalGroupEntity, com.example.services.GoogleOrgGroupEntity> {
        val group = createExternalGroup("GOOGLE_ORG", "google", domain, name)
        val response = records.insert("GoogleOrgGroup") {
            values("""{"id":"${group.id}","domain":${json.encodeToString(domain)}}""")
        }
        val detail = json.decodeFromString<List<com.example.services.GoogleOrgGroupEntity>>(response.toString()).first()
        return group to detail
    }

    suspend fun registerGoogleGroup(domain: String, providerGroupId: String, email: String, name: String): Pair<com.example.services.ExternalGroupEntity, com.example.services.GoogleOrgGroupEntity> {
        val response = records.function("storageRegisterGoogleGroup", json.parseToJsonElement(json.encodeToString(mapOf("p_domain" to domain, "p_provider_group_id" to providerGroupId, "p_email" to email, "p_name" to name))).jsonObject)
        val assetId = json.decodeFromString<String>(response.toString())
        return getGoogleGroups().first { it.first.id == assetId }
    }

    suspend fun getGoogleOrgMembershipsByGroup(externalGroupId: String): List<com.example.services.GoogleOrgMembershipEntity> {
        val response = records.select("GoogleOrgMembership") {
            eq("external_group_id", "$externalGroupId")
        }
        return json.decodeFromString(response.toString())
    }

    suspend fun createGoogleOrgMembership(externalGroupId: String, groupId: String, permission: String): com.example.services.GoogleOrgMembershipEntity =
        createGoogleMembership(externalGroupId, groupId, permission, "GOOGLE_ORG")

    suspend fun createGoogleGroupMembership(externalGroupId: String, groupId: String): com.example.services.GoogleOrgMembershipEntity {
        val response = records.function("storageCreateGoogleMembership", json.parseToJsonElement(json.encodeToString(mapOf("p_external_group_id" to externalGroupId, "p_group_id" to groupId))).jsonObject)
        val id = json.decodeFromString<String>(response.toString())
        return requireNotNull(getGoogleOrgMembershipById(id)) { "Google Group mapping not found after creation" }
    }

    suspend fun deleteGoogleGroupMembership(membershipId: String): Boolean {
        val response = records.function("storageDeleteGoogleMembership", json.parseToJsonElement(json.encodeToString(mapOf("p_membership_id" to membershipId))).jsonObject)
        return json.decodeFromString(response.toString())
    }

    private suspend fun createGoogleMembership(externalGroupId: String, groupId: String, permission: String, groupType: String): com.example.services.GoogleOrgMembershipEntity {
        val target = getExternalGroupById(externalGroupId)
        require(target?.tenant_name == "google" && target.group_type == groupType) { "Google target not found" }
        val policyResponse = records.insert("ExternalGroupAccess") {
            values("""{"policy_type":"$groupType","group_id":"$groupId","external_group_id":"$externalGroupId","permission":"$permission","sync_status":"PENDING"}""")
        }
        val policyId = json.decodeFromString<List<com.example.services.ExternalGroupAccessEntity>>(policyResponse.toString()).first().id

        val response = records.insert("GoogleOrgMembership") {
            values("""{"id":"$policyId","external_group_id":"$externalGroupId","group_id":"$groupId","permission":"$permission"}""")
        }
        return json.decodeFromString<List<com.example.services.GoogleOrgMembershipEntity>>(response.toString()).first()
    }

    suspend fun upsertGoogleOrgMembership(externalGroupId: String, groupId: String, permission: String): com.example.services.GoogleOrgMembershipEntity {
        val existing = getGoogleOrgMembershipsByGroup(externalGroupId).firstOrNull { it.group_id == groupId }
        if (existing != null) {
            updateExternalGroupAccess(existing.id, """{"permission":"$permission"}""")
            return existing.copy(permission = permission)
        }
        return createGoogleOrgMembership(externalGroupId, groupId, permission)
    }

    suspend fun deleteGoogleOrgMembership(id: String): Boolean {
        records.delete("ExternalGroupAccess") {
            eq("_uuid_id", "$id")
        }
        return true
    }

    suspend fun getGoogleOrgMembershipById(id: String): com.example.services.GoogleOrgMembershipEntity? {
        val response = records.select("GoogleOrgMembership") {
            eq("id", "$id")
        }
        return json.decodeFromString<List<com.example.services.GoogleOrgMembershipEntity>>(response.toString()).firstOrNull()
    }

    suspend fun updateGoogleMembershipSyncStatus(externalGroupId: String, syncStatus: String) {
        records.update("GoogleOrgMembership") {
            eq("external_group_id", "$externalGroupId")
            values("""{"sync_status":"$syncStatus"}""")
        }
        updateExternalGroupAccessesForExternalGroup(externalGroupId, """{"sync_status":"$syncStatus"}""")
    }

    // -------------------------------------------------------------------------
    // ViaAccess: Sync jobs
    // -------------------------------------------------------------------------

    /**
     * Atomically claim the next runnable sync job and return its updated row.
     *
     * "Runnable" means:
     *   - status = PENDING (never started, or reset from a terminal state), OR
     *   - status = FAILED and next_retry_at is null or in the past (retry-eligible)
     *
     * The core module claims a row atomically with FOR UPDATE SKIP LOCKED. Concurrent
     * workers cannot claim the same job, and a simulation can select its own group type.
     */
    suspend fun claimNextSyncJob(groupType: String? = null): com.example.services.SyncJobEntity? {
        val result = records.function("storageClaimSyncJob", kotlinx.serialization.json.buildJsonObject {
            if (groupType != null) put("group_type", kotlinx.serialization.json.JsonPrimitive(groupType))
        })
        return if (result == kotlinx.serialization.json.JsonNull) null else json.decodeFromString(result.toString())
    }

    suspend fun getLatestSyncJobForExternalGroup(externalGroupId: String): com.example.services.SyncJobEntity? {
        val result = records.function("storageLatestSyncJob", kotlinx.serialization.json.buildJsonObject {
            put("external_group_id", kotlinx.serialization.json.JsonPrimitive(externalGroupId))
        })
        return if (result == kotlinx.serialization.json.JsonNull) null else json.decodeFromString(result.toString())
    }

    suspend fun getSyncJobById(id: String): com.example.services.SyncJobEntity? {
        val response = records.select("SyncJob") {
            eq("_uuid_id", "$id")
        }
        return json.decodeFromString<List<com.example.services.SyncJobEntity>>(response.toString()).firstOrNull()
    }

    suspend fun getGroupIdsWithMembershipsOnExternalGroup(externalGroupId: String): List<String> {
        val groupIds = mutableSetOf<String>()
        for (model in listOf("GitHubTeamMembership", "AsanaProjectMembership", "DiscordOrgMembership", "GoogleOrgMembership")) {
            val response = records.select(model) {
                fields("group_id")
                eq("external_group_id", "$externalGroupId")
            }
            json.decodeFromString<List<Map<String, String>>>(response.toString())
                .mapNotNull { it["group_id"] }
                .forEach { groupIds.add(it) }
        }
        return groupIds.toList()
    }

    suspend fun getServerIdsWithStalePendingRoleMemberships(): List<String> {
        // Find all discord role memberships stuck in PENDING with no active server reconcile job.
        val response = records.select("DiscordServerRoleMembership") {
            fields("external_group_id")
            eq("sync_status", "PENDING")
        }
        val roleGroupIds = json.decodeFromString<List<Map<String, String>>>(response.toString())
            .mapNotNull { it["external_group_id"] }
            .toSet()
        if (roleGroupIds.isEmpty()) return emptyList()

        // Map role external_group_id -> server_id
        val serverIds = mutableSetOf<String>()
        for (roleGroupId in roleGroupIds) {
            val roleResponse = records.select("DiscordServerRoleGroup") {
                fields("server_id")
                eq("external_group_id", "$roleGroupId")
                limit = 1
            }
            json.decodeFromString<List<Map<String, String>>>(roleResponse.toString())
                .firstOrNull()?.get("server_id")?.let { serverIds.add(it) }
        }
        return serverIds.toList()
    }

    suspend fun hasPendingReconcileJobsForExternalGroup(externalGroupId: String): Boolean {
        // FAILED jobs that have a future next_retry_at are still "live" — they will be
        // retried by the worker. Include them so maybeArchiveDeletingGroups doesn't fire
        // while a sync is scheduled to retry.
        val response = records.select("SyncJob") {
            fields("id")
            eq("external_group_id", "$externalGroupId")
            eq("action", "RECONCILE_ASSET")
            oneOf("status", listOf("PENDING","RUNNING","FAILED"))
            limit = 1
        }
        return json.decodeFromString<List<Map<String, String>>>(response.toString()).isNotEmpty()
    }

    suspend fun createSyncJob(
        externalGroupId: String,
        groupType: String,
        tenantName: String,
        action: String
    ): com.example.services.SyncJobEntity {
        val result = records.function("storageCreateSyncJob", json.parseToJsonElement(
            """{"external_group_id":"$externalGroupId","group_type":"$groupType","tenant_name":"$tenantName","action":"$action"}"""
        ).jsonObject)
        return json.decodeFromString(result.toString())
    }

    suspend fun updateSyncJob(
        id: String,
        status: String,
        lastError: String? = null,
        planSummary: String? = null,
        attemptCount: Int? = null,
        nextRetryAt: String? = null,
    ): com.example.services.SyncJobEntity {
        val completedAt = if (status in listOf("SUCCEEDED", "FAILED", "EXHAUSTED", "ABANDONED")) "\"now()\"" else "null"
        val errorJson = if (lastError != null) "\"${lastError.replace("\"", "\\\"")}\"" else "null"
        val summaryJson = if (planSummary != null) "\"${planSummary.replace("\"", "\\\"")}\"" else "null"
        val nextRetryJson = if (nextRetryAt != null) "\"$nextRetryAt\"" else "null"
        val attemptFragment = if (attemptCount != null) ""","attempt_count":$attemptCount""" else ""
        val body = """{"status":"$status","last_error":$errorJson,"plan_summary":$summaryJson,"completed_at":$completedAt,"next_retry_at":$nextRetryJson$attemptFragment}"""
        val response = records.update("SyncJob") {
            eq("_uuid_id", "$id")
            values(body)
        }
        return json.decodeFromString<List<com.example.services.SyncJobEntity>>(response.toString()).first()
    }

    // -------------------------------------------------------------------------
    // ViaAccess: External identities
    // -------------------------------------------------------------------------

    suspend fun getExternalIdentitiesForPerson(personId: String): List<com.example.services.ExternalIdentityEntity> {
        val response = records.select("ExternalIdentity") {
            eq("person_id", "$personId")
        }
        return json.decodeFromString(response.toString())
    }

    suspend fun getExternalIdentitiesByProvider(provider: String): List<com.example.services.ExternalIdentityEntity> {
        val response = records.select("ExternalIdentity") {
            eq("provider", "$provider")
        }
        return json.decodeFromString(response.toString())
    }

    suspend fun getExternalIdentitiesForPersonsAndProvider(
        personIds: List<String>,
        provider: String
    ): List<com.example.services.ExternalIdentityEntity> {
        if (personIds.isEmpty()) return emptyList()
        val response = records.select("ExternalIdentity") {
            eq("provider", "$provider")
            oneOf("person_id", personIds)
        }
        return json.decodeFromString(response.toString())
    }

    suspend fun upsertExternalIdentity(
        personId: String,
        provider: String,
        externalUserId: String,
        externalUsername: String,
        verified: Boolean = false
    ): com.example.services.ExternalIdentityEntity {
        val verifiedAt = if (verified) json.encodeToString(java.time.Instant.now().toString()) else "null"
        val body = """{"person_id":"$personId","provider":"$provider","external_user_id":"$externalUserId","external_username":"$externalUsername","verified_at":$verifiedAt}"""
        val result = records.function("storageUpsertExternalIdentity", json.parseToJsonElement(body).jsonObject)
        return json.decodeFromString(result.toString())
    }

    // -------------------------------------------------------------------------
    // ViaAccess: Cross-tenant membership summary (for Group.accessSummary)
    // -------------------------------------------------------------------------

    suspend fun getPolicySummaryForGroups(groupIds: List<String>): Map<String, List<com.example.services.PolicySummaryRow>> {
        if (groupIds.isEmpty()) return emptyMap()
        val result = groupIds.associateWithTo(mutableMapOf()) { mutableListOf<com.example.services.PolicySummaryRow>() }

        val response = records.select("ExternalGroupAccess") {
            oneOf("group_id", groupIds)
        }
        val policies = json.decodeFromString<List<com.example.services.ExternalGroupAccessEntity>>(response.toString())
        val externalGroupIds = policies.map { it.external_group_id }.distinct()
        val groups = if (externalGroupIds.isEmpty()) emptyMap() else {
            val groupRecords = records.select("ExternalGroup") { oneOf("_uuid_id", externalGroupIds) }
            json.decodeFromString<List<com.example.services.ExternalGroupEntity>>(groupRecords.toString()).associateBy { it.id }
        }
        for (policy in policies) {
            val externalGroup = groups[policy.external_group_id] ?: continue
            result[policy.group_id]?.add(com.example.services.PolicySummaryRow(
                id = policy.id, external_group_id = policy.external_group_id,
                group_type = externalGroup.group_type, group_name = externalGroup.name,
                external_id = externalGroup.external_id, permission = policy.permission,
                sync_status = policy.sync_status,
            ))
        }

        // Enrich non-healthy rows with the last_error from the most recent failed/blocked sync job
        val allRows = result.values.flatten()
        val unhealthyEgIds = allRows
            .filter { it.sync_status != "HEALTHY" }
            .map { it.external_group_id }
            .distinct()

        if (unhealthyEgIds.isNotEmpty()) {
            @Serializable
            data class SyncJobError(
                val external_group_id: String,
                val last_error: String? = null,
            )
            val syncJobResponse = records.select("SyncJob") {
                fields("external_group_id", "last_error")
                oneOf("external_group_id", unhealthyEgIds)
                oneOf("status", listOf("BLOCKED","FAILED","EXHAUSTED"))
                order("created_at", ascending = false)
            }
            val lastErrors = json.decodeFromString<List<SyncJobError>>(syncJobResponse.toString())
                .groupBy { it.external_group_id }
                .mapValues { (_, jobs) -> jobs.firstOrNull()?.last_error }

            // Rebuild result with last_error populated
            for ((groupId, rows) in result) {
                result[groupId] = rows.map { row ->
                    if (row.sync_status != "HEALTHY") {
                        row.copy(last_error = lastErrors[row.external_group_id])
                    } else row
                }.toMutableList()
            }
        }

        return result
    }

    suspend fun getPolicySummaryForGroup(groupId: String): List<com.example.services.PolicySummaryRow> =
        getPolicySummaryForGroups(listOf(groupId))[groupId].orEmpty()

    // -------------------------------------------------------------------------
    // Admin: provider user roster + invite-and-link
    // -------------------------------------------------------------------------

    suspend fun getExternalIdentitiesByProviderWithPersons(provider: String): List<com.example.services.ExternalIdentityEntity> {
        val response = records.select("ExternalIdentity") {
            eq("provider", "$provider")
        }
        return json.decodeFromString(response.toString())
    }

    // -------------------------------------------------------------------------
    // ViaAccess: Tenant permission check and affected-asset lookup
    // -------------------------------------------------------------------------

    /**
     * Checks whether the given user has at least the required permission on the named tenant.
     * Calls `check_tenant_permission_for_user` which accepts a user_id parameter so the
     * backend can call it via service role without needing auth.uid() session context.
     */
    suspend fun userHasTenantPermission(
        userId: String,
        tenantName: String,
        required: com.example.services.TenantPermission
    ): Boolean {
        val body = """{"p_user_id":"$userId","p_tenant":"$tenantName","p_required_permission":"${required.name}"}"""
        val response = records.function("storageCheckTenantPermission", json.parseToJsonElement(body).jsonObject)
        val responseBody = response.toString()
        return json.decodeFromString<Boolean>(responseBody)
    }

    /**
     * Returns all external groups that have a membership referencing the given ViaAccess group.
     * Queries github_team_memberships and asana_project_memberships for the group,
     * then resolves each external group.
     */
    suspend fun getExternalGroupsAffectedByGroup(groupId: String): List<com.example.services.AffectedAsset> {
        val affected = mutableListOf<com.example.services.AffectedAsset>()

        @Serializable data class MembershipRow(val external_group_id: String)

        // GitHub team memberships
        val teamResponse = records.select("GitHubTeamMembership") {
            fields("external_group_id")
            eq("group_id", "$groupId")
        }
        for (p in json.decodeFromString<List<MembershipRow>>(teamResponse.toString())) {
            val eg = getExternalGroupById(p.external_group_id) ?: continue
            affected.add(com.example.services.AffectedAsset(assetId = eg.id, assetType = eg.group_type, tenantName = eg.tenant_name))
        }

        // Asana project memberships
        val asanaProjectResponse = records.select("AsanaProjectMembership") {
            fields("external_group_id")
            eq("group_id", "$groupId")
        }
        for (p in json.decodeFromString<List<MembershipRow>>(asanaProjectResponse.toString())) {
            val eg = getExternalGroupById(p.external_group_id) ?: continue
            affected.add(com.example.services.AffectedAsset(assetId = eg.id, assetType = eg.group_type, tenantName = eg.tenant_name))
        }

        // Discord org memberships
        val discordResponse = records.select("DiscordOrgMembership") {
            fields("external_group_id")
            eq("group_id", "$groupId")
        }
        for (p in json.decodeFromString<List<MembershipRow>>(discordResponse.toString())) {
            val eg = getExternalGroupById(p.external_group_id) ?: continue
            affected.add(com.example.services.AffectedAsset(assetId = eg.id, assetType = eg.group_type, tenantName = eg.tenant_name))
        }

        // Google org memberships
        val googleResponse = records.select("GoogleOrgMembership") {
            fields("external_group_id")
            eq("group_id", "$groupId")
        }
        for (p in json.decodeFromString<List<MembershipRow>>(googleResponse.toString())) {
            val eg = getExternalGroupById(p.external_group_id) ?: continue
            affected.add(com.example.services.AffectedAsset(assetId = eg.id, assetType = eg.group_type, tenantName = eg.tenant_name))
        }

        return affected
    }

    // -------------------------------------------------------------------------
    // ViaAccess: Single-membership lookups (used before deletion for reconcile)
    // -------------------------------------------------------------------------

    suspend fun getGitHubTeamMembershipById(id: String): com.example.services.GitHubTeamMembershipEntity? {
        val response = records.select("GitHubTeamMembership") {
            eq("id", "$id")
        }
        return json.decodeFromString<List<com.example.services.GitHubTeamMembershipEntity>>(response.toString()).firstOrNull()
    }

    suspend fun getGitHubOrgMembershipsByGroup(externalGroupId: String): List<com.example.services.GitHubOrgMembershipEntity> {
        val response = records.select("GitHubOrgMembership") {
            eq("external_group_id", "$externalGroupId")
        }
        return json.decodeFromString(response.toString())
    }

    suspend fun createGitHubOrgMembership(externalGroupId: String, groupId: String, permission: String): com.example.services.GitHubOrgMembershipEntity {
        val policyResponse = records.insert("ExternalGroupAccess") {
            values("""{"policy_type":"GITHUB_ORG","group_id":"$groupId","external_group_id":"$externalGroupId","permission":"$permission","sync_status":"PENDING"}""")
        }
        val policyId = json.decodeFromString<List<com.example.services.ExternalGroupAccessEntity>>(policyResponse.toString()).first().id

        val response = records.insert("GitHubOrgMembership") {
            values("""{"id":"$policyId","external_group_id":"$externalGroupId","group_id":"$groupId","permission":"$permission"}""")
        }
        return json.decodeFromString<List<com.example.services.GitHubOrgMembershipEntity>>(response.toString()).first()
    }

    suspend fun deleteGitHubOrgMembership(id: String): Boolean {
        records.delete("ExternalGroupAccess") {
            eq("_uuid_id", "$id")
        }
        return true
    }

    suspend fun getGitHubOrgMembershipById(id: String): com.example.services.GitHubOrgMembershipEntity? {
        val response = records.select("GitHubOrgMembership") {
            eq("id", "$id")
        }
        return json.decodeFromString<List<com.example.services.GitHubOrgMembershipEntity>>(response.toString()).firstOrNull()
    }

    suspend fun getAsanaProjectMembershipById(id: String): com.example.services.AsanaProjectMembershipEntity? {
        val response = records.select("AsanaProjectMembership") {
            eq("id", "$id")
        }
        return json.decodeFromString<List<com.example.services.AsanaProjectMembershipEntity>>(response.toString()).firstOrNull()
    }

    /**
     * Update sync_status on all membership rows for a given external group.
     * Called by the sync executor after a job SUCCEEDS or FAILS.
     */
    suspend fun updateMembershipSyncStatus(externalGroupId: String, syncStatus: String) {
        val body = """{"sync_status":"$syncStatus"}"""
        for (model in listOf("GitHubTeamMembership", "AsanaProjectMembership")) {
            records.update(model) {
                eq("external_group_id", "$externalGroupId")
                values(body)
            }
        }
        updateExternalGroupAccessesForExternalGroup(externalGroupId, body)
    }

    // -------------------------------------------------------------------------
    // ViaAccess Phase 4: Access requests
    // -------------------------------------------------------------------------

    suspend fun getRequestableExternalGroups(tenantName: String?, query: String?): List<com.example.services.ExternalGroupEntity> {
        val response = records.select("ExternalGroup") {
            eq("requestable", true)
            if (tenantName != null) eq("tenant_name", "$tenantName")
            if (!query.isNullOrBlank()) ilike("name", "%$query%")
        }
        return json.decodeFromString(response.toString())
    }

    suspend fun createAccessRequest(
        tenantName: String,
        externalGroupId: String,
        groupId: String,
        requestedPermission: String,
        requestedBy: String,
    ): com.example.services.AccessRequestEntity {
        val body = """{"tenant_name":"$tenantName","external_group_id":"$externalGroupId","group_id":"$groupId","requested_permission":"$requestedPermission","requested_by":"$requestedBy"}"""
        val response = records.insert("AccessRequest") {
            values(body)
        }
        return json.decodeFromString<List<com.example.services.AccessRequestEntity>>(response.toString()).first()
    }

    suspend fun getAccessRequestById(id: String): com.example.services.AccessRequestEntity? {
        val response = records.select("AccessRequest") {
            eq("_uuid_id", "$id")
        }
        return json.decodeFromString<List<com.example.services.AccessRequestEntity>>(response.toString()).firstOrNull()
    }

    suspend fun getPendingAccessRequests(tenantName: String): List<com.example.services.AccessRequestEntity> {
        val response = records.select("AccessRequest") {
            eq("tenant_name", "$tenantName")
            eq("status", "PENDING")
            order("requested_at", ascending = true)
        }
        return json.decodeFromString(response.toString())
    }

    // Atomic compare-and-swap: only transitions from PENDING to the target status.
    // Returns null if the row was already processed by another reviewer (status != PENDING).
    suspend fun transitionAccessRequestFromPending(
        id: String,
        status: String,
        reviewedBy: String? = null,
        reviewerNote: String? = null,
    ): com.example.services.AccessRequestEntity? {
        val reviewedByJson = if (reviewedBy != null) "\"$reviewedBy\"" else "null"
        val noteJson = if (reviewerNote != null) "\"${reviewerNote.replace("\"", "\\\"")}\"" else "null"
        val body = """{"status":"$status","reviewed_by":$reviewedByJson,"reviewer_note":$noteJson,"reviewed_at":"now()"}"""
        val response = records.update("AccessRequest") {
            eq("_uuid_id", "$id")
            eq("status", "PENDING")
            values(body)
        }
        return json.decodeFromString<List<com.example.services.AccessRequestEntity>>(response.toString()).firstOrNull()
    }

    // -------------------------------------------------------------------------
    // ViaAccess: import requests
    // -------------------------------------------------------------------------

    suspend fun createImportRequest(
        tenantName: String,
        teamSlug: String,
        teamName: String,
        org: String,
        groupName: String,
        requestedBy: String,
    ): com.example.services.ImportRequestEntity {
        val body = """{"tenant_name":"$tenantName","team_slug":"$teamSlug","team_name":"${teamName.replace("\"","\\\"")}","org":"$org","group_name":"${groupName.replace("\"","\\\"")}","requested_by":"$requestedBy"}"""
        val response = records.insert("ImportRequest") {
            values(body)
        }
        return json.decodeFromString<List<com.example.services.ImportRequestEntity>>(response.toString()).first()
    }

    suspend fun getPendingImportRequests(tenantName: String): List<com.example.services.ImportRequestEntity> {
        val response = records.select("ImportRequest") {
            eq("tenant_name", "$tenantName")
            eq("status", "PENDING")
            order("requested_at", ascending = false)
        }
        return json.decodeFromString(response.toString())
    }

    suspend fun getImportRequestById(id: String): com.example.services.ImportRequestEntity? {
        val response = records.select("ImportRequest") {
            eq("_uuid_id", "$id")
        }
        return json.decodeFromString<List<com.example.services.ImportRequestEntity>>(
            response.toString()
        ).firstOrNull()
    }

    suspend fun updateImportRequest(
        id: String,
        status: String,
        reviewedBy: String? = null,
        reviewerNote: String? = null,
        resultGroupId: String? = null,
        resultImported: Int? = null,
        resultAlreadyMember: Int? = null,
    ): com.example.services.ImportRequestEntity? {
        val reviewedByJson = if (reviewedBy != null) "\"$reviewedBy\"" else "null"
        val noteJson = if (reviewerNote != null) "\"${reviewerNote.replace("\"", "\\\"")}\"" else "null"
        val groupIdJson = if (resultGroupId != null) "\"$resultGroupId\"" else "null"
        val importedJson = resultImported?.toString() ?: "null"
        val alreadyMemberJson = resultAlreadyMember?.toString() ?: "null"
        val body = """{"status":"$status","reviewed_by":$reviewedByJson,"reviewer_note":$noteJson,"reviewed_at":"now()","result_group_id":$groupIdJson,"result_imported":$importedJson,"result_already_member":$alreadyMemberJson}"""
        val response = records.update("ImportRequest") {
            eq("_uuid_id", "$id")
            eq("status", "PENDING")
            values(body)
        }
        return json.decodeFromString<List<com.example.services.ImportRequestEntity>>(response.toString()).firstOrNull()
    }

    /**
     * Invite a new user by email via Supabase Admin API (service role required).
     * Creates a Supabase Auth account and sends an invite email.
     * Returns the new user's ID.
     */
    /**
     * Generate a real session token for a user by their auth UUID.
     * Uses generate_link + verify flow via Supabase Admin API.
     * Returns Pair(accessToken, email).
     */
    suspend fun generateImpersonationToken(
        authUserId: String,
        serviceRoleKey: String,
        anonKey: String,
        serviceRoleJwt: String = serviceRoleKey,
    ): Pair<String, String?> {
        // Step 1: fetch the user's email
        val userResp: HttpResponse = httpClient.get("$supabaseUrl/auth/v1/admin/users/$authUserId") {
            header("Authorization", "Bearer $serviceRoleJwt")
            header("apikey", serviceRoleKey)
        }
        val userObj = json.decodeFromString<kotlinx.serialization.json.JsonObject>(userResp.bodyAsText())
        val email = (userObj["email"] as? kotlinx.serialization.json.JsonPrimitive)?.content
            ?: error("User $authUserId has no email — cannot impersonate")

        // Step 2: generate a magic link token
        val linkResp: HttpResponse = httpClient.post("$supabaseUrl/auth/v1/admin/generate_link") {
            header("Authorization", "Bearer $serviceRoleJwt")
            header("apikey", serviceRoleKey)
            contentType(ContentType.Application.Json)
            setBody("""{"type":"magiclink","email":"$email"}""")
        }
        val linkObj = json.decodeFromString<kotlinx.serialization.json.JsonObject>(linkResp.bodyAsText())
        val tokenHash = (linkObj["hashed_token"] as? kotlinx.serialization.json.JsonPrimitive)?.content
            ?: error("Failed to generate magic link: ${linkResp.bodyAsText()}")

        // Step 3: verify the token hash to get a real session
        val verifyResp: HttpResponse = httpClient.post("$supabaseUrl/auth/v1/verify") {
            header("apikey", anonKey)
            contentType(ContentType.Application.Json)
            setBody("""{"type":"magiclink","token_hash":"$tokenHash"}""")
        }
        val verifyObj = json.decodeFromString<kotlinx.serialization.json.JsonObject>(verifyResp.bodyAsText())
        val accessToken = (verifyObj["access_token"] as? kotlinx.serialization.json.JsonPrimitive)?.content
            ?: error("Failed to verify token: ${verifyResp.bodyAsText()}")

        return Pair(accessToken, email)
    }

    suspend fun inviteUserByEmail(email: String, serviceRoleKey: String, serviceRoleJwt: String = serviceRoleKey): String {
        val response: HttpResponse = httpClient.post("$supabaseUrl/auth/v1/admin/users") {
            header("Authorization", "Bearer $serviceRoleJwt")
            header("apikey", serviceRoleKey)
            contentType(ContentType.Application.Json)
            setBody("""{"email":"$email","email_confirm":false,"send_invitation":true}""")
        }
        val body = response.bodyAsText()
        return json.decodeFromString<kotlinx.serialization.json.JsonObject>(body)["id"]
            ?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
            ?: error("Failed to create user: $body")
    }

    // -------------------------------------------------------------------------
    // ViaAccess: Onboarding requests
    // -------------------------------------------------------------------------

    suspend fun createOnboardingRequest(personId: String): com.example.services.OnboardingRequestEntity {
        val response = records.insert("OnboardingRequest") {
            values("""{"person_id":"$personId"}""")
        }
        return json.decodeFromString<List<com.example.services.OnboardingRequestEntity>>(response.toString()).first()
    }

    suspend fun updateOnboardingRequest(id: String, body: String): com.example.services.OnboardingRequestEntity {
        val response = records.update("OnboardingRequest") {
            eq("_uuid_id", "$id")
            values(body)
        }
        return json.decodeFromString<List<com.example.services.OnboardingRequestEntity>>(response.toString()).first()
    }

    suspend fun getOnboardingRequestsByStatus(status: String): List<com.example.services.OnboardingRequestEntity> {
        val response = records.select("OnboardingRequest") {
            eq("status", "$status")
        }
        return json.decodeFromString(response.toString())
    }

    suspend fun getOnboardingRequestByPerson(personId: String): com.example.services.OnboardingRequestEntity? {
        val response = records.select("OnboardingRequest") {
            eq("person_id", "$personId")
            limit = 1
        }
        return json.decodeFromString<List<com.example.services.OnboardingRequestEntity>>(response.toString()).firstOrNull()
    }

    suspend fun getOnboardingRequestById(id: String): com.example.services.OnboardingRequestEntity? {
        val response = records.select("OnboardingRequest") {
            eq("_uuid_id", "$id")
        }
        return json.decodeFromString<List<com.example.services.OnboardingRequestEntity>>(response.toString()).firstOrNull()
    }

    suspend fun createAuthUserForPerson(
        email: String,
        personId: String,
        serviceRoleKey: String,
        serviceRoleJwt: String = serviceRoleKey,
    ) {
        val response: HttpResponse = httpClient.post("$supabaseUrl/auth/v1/admin/users") {
            header("Authorization", "Bearer $serviceRoleJwt")
            header("apikey", serviceRoleKey)
            contentType(ContentType.Application.Json)
            setBody("""{"email":"$email","email_confirm":true,"app_metadata":{"is_admin":false}}""")
        }
        val body = response.bodyAsText()
        val authId = json.decodeFromString<kotlinx.serialization.json.JsonObject>(body)["id"]
            ?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
            ?: return // user may already exist

        // The create_person_for_new_user trigger fires and creates a blank person for this auth user.
        // Delete that blank so the unique constraint on auth_user_id doesn't block linking the real person.
        records.delete("Person") {
            eq("auth_user_id", "$authId")
            neq("_uuid_id", "$personId")
        }

        // Link the real person to this auth user
        records.update("Person") {
            eq("_uuid_id", "$personId")
            values("""{"auth_user_id":"$authId"}""")
        }
    }

    suspend fun sendMagicLinkInvite(
        email: String,
        redirectTo: String,
        serviceRoleKey: String,
        anonKey: String,
        serviceRoleJwt: String = serviceRoleKey,
    ) {
        val smtpHost = System.getenv("SMTP_HOST")

        if (smtpHost != null) {
            // SMTP configured: generate link via admin API, rewrite internal URL to public proxy,
            // then send via SMTP (Mailpit locally, Resend in prod — same code path).
            val resp: HttpResponse = httpClient.post("$supabaseUrl/auth/v1/admin/generate_link") {
                header("Authorization", "Bearer $serviceRoleJwt")
                header("apikey", serviceRoleKey)
                contentType(ContentType.Application.Json)
                setBody("""{"type":"magiclink","email":"$email","redirect_to":"$redirectTo"}""")
            }
            val obj = json.decodeFromString<kotlinx.serialization.json.JsonObject>(resp.bodyAsText())
            val actionLink = (obj["action_link"] as? kotlinx.serialization.json.JsonPrimitive)?.content
                ?: return

            val publicUrl = System.getenv("SUPABASE_PUBLIC_URL") ?: supabaseUrl
            val publicLink = actionLink
                .replace("http://127.0.0.1:54321", publicUrl)
                .replace("http://localhost:54321", publicUrl)

            SmtpMailer.send(
                to = email,
                subject = "Your ViaAccess Magic Link",
                body = "Click the link below to sign in to ViaAccess:\n\n$publicLink\n\nThis link expires in 1 hour."
            )
        } else {
            // No SMTP configured: delegate to Supabase's built-in email delivery (production
            // hosted Supabase sends real emails with the correct URLs automatically).
            httpClient.post("$supabaseUrl/auth/v1/otp") {
                header("apikey", anonKey)
                contentType(ContentType.Application.Json)
                setBody("""{"email":"$email","create_user":false,"options":{"redirect_to":"$redirectTo"}}""")
            }
        }
    }
}
