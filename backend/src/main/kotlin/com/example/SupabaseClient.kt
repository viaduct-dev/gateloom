package com.example

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.user.UserInfo
import dev.viaduct.persistence.runtime.db.UpstreamGraphqlException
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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put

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

    // GoTrue admin and pg_graphql Authorization both require a JWT-shaped service-role token.
    // The API gateway separately accepts the configured service-role key in the apikey header.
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
            accessToken = serviceRoleJwt,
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

private const val GROUP_FIELDS = "uuidId name description createdBy createdAt updatedAt status"
private const val GROUP_MEMBER_FIELDS = "uuidId groupId personId joinedAt"
private const val PERSON_FIELDS = "id uuidId displayName email authUserId createdAt"
private const val EXTERNAL_GROUP_FIELDS = "id uuidId groupType tenantName externalId name requestable createdAt"
private const val TENANT_ASSET_FIELDS = "uuidId tenantName createdAt"
private const val TENANT_ASSET_POLICY_FIELDS = "uuidId tenantAssetId groupId permission createdAt"

class AuthenticatedSupabaseClient internal constructor(
    private val httpClient: HttpClient,
    private val accessToken: String,
    private val supabaseUrl: String,
    private val supabaseKey: String,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val databaseClient = PgGraphqlDatabase(httpClient, supabaseUrl, accessToken, supabaseKey)

    private fun idColumn(@Suppress("UNUSED_PARAMETER") table: String): String = "_uuid_id"

    private fun equalityFilter(field: String, value: String) =
        buildJsonObject { put(field, buildJsonObject { put("eq", value) }) }

    private fun mutationFilter(filter: kotlinx.serialization.json.JsonObject) =
        buildJsonObject {
            put("filter", filter)
            put("atMost", 1_000_000)
        }

    private suspend fun groupMembers(
        filter: kotlinx.serialization.json.JsonObject,
        first: Int = 10_000,
    ) =
        databaseClient.queryRecords(
            document =
                "query GroupMembers(\$filter: GroupMemberFilter, \$first: Int) { " +
                    "groupMemberCollection(filter: \$filter, first: \$first) { " +
                    "edges { node { $GROUP_MEMBER_FIELDS } } } }",
            variables = buildJsonObject {
                put("filter", filter)
                put("first", first)
            },
            responseKey = "groupMemberCollection",
        )

    private suspend fun persons(
        filter: JsonObject = buildJsonObject {},
        first: Int = 10_000,
        ordered: Boolean = false,
    ): JsonArray {
        val order = if (ordered) ", orderBy: [{ createdAt: AscNullsFirst }]" else ""
        return databaseClient.queryRecords(
            document =
                "query Persons(\$filter: PersonFilter, \$first: Int) { " +
                    "personCollection(filter: \$filter, first: \$first$order) { " +
                    "edges { node { $PERSON_FIELDS } } } }",
            variables = buildJsonObject {
                put("filter", filter)
                put("first", first)
            },
            responseKey = "personCollection",
        )
    }

    private suspend fun insertPerson(values: JsonObject): com.example.services.PersonEntity {
        val records =
            databaseClient.mutationRecords(
                document =
                    "mutation InsertPerson(\$objects: [PersonInsertInput!]!) { " +
                        "insertIntoPersonCollection(objects: \$objects) { records { $PERSON_FIELDS } } }",
                variables = buildJsonObject { put("objects", buildJsonArray { add(values) }) },
                responseKey = "insertIntoPersonCollection",
            )
        return json.decodeFromJsonElement<List<com.example.services.PersonEntity>>(records).first()
    }

    private suspend fun updatePersonFields(filter: JsonObject, values: JsonObject): com.example.services.PersonEntity {
        val records =
            databaseClient.mutationRecords(
                document =
                    "mutation UpdatePerson(\$set: PersonUpdateInput!, \$filter: PersonFilter!, \$atMost: Int!) { " +
                        "updatePersonCollection(set: \$set, filter: \$filter, atMost: \$atMost) { " +
                        "records { $PERSON_FIELDS } } }",
                variables = buildJsonObject {
                    put("set", values)
                    put("filter", filter)
                    put("atMost", 1_000_000)
                },
                responseKey = "updatePersonCollection",
            )
        return json.decodeFromJsonElement<List<com.example.services.PersonEntity>>(records).first()
    }

    private suspend fun deleteByUuid(type: String, filterType: String, collection: String, id: String) {
        databaseClient.execute(
            document =
                "mutation Delete(\$filter: $filterType!, \$atMost: Int!) { " +
                    "deleteFrom${type}Collection(filter: \$filter, atMost: \$atMost) { affectedCount } }",
            variables = mutationFilter(equalityFilter("uuidId", id)),
            responseKey = "deleteFrom${collection}Collection",
        )
    }

    private suspend fun updateGroupFields(
        groupId: String,
        values: JsonObject,
    ): com.example.services.CheckboxGroupEntity {
        val records =
            databaseClient.mutationRecords(
                document =
                    "mutation UpdateGroup(\$set: GroupUpdateInput!, \$filter: GroupFilter!, \$atMost: Int!) { " +
                        "updateGroupCollection(set: \$set, filter: \$filter, atMost: \$atMost) { " +
                        "records { $GROUP_FIELDS } } }",
                variables = buildJsonObject {
                    put("set", values)
                    put("filter", equalityFilter("uuidId", groupId))
                    put("atMost", 1)
                },
                responseKey = "updateGroupCollection",
            )
        return json.decodeFromJsonElement<List<com.example.services.CheckboxGroupEntity>>(records).first()
    }

    private suspend fun externalGroups(
        filter: JsonObject = buildJsonObject {},
        first: Int = 10_000,
    ): JsonArray =
        databaseClient.queryRecords(
            document =
                "query ExternalGroups(\$filter: ExternalGroupFilter, \$first: Int) { " +
                    "externalGroupCollection(filter: \$filter, first: \$first, " +
                    "orderBy: [{ createdAt: AscNullsFirst }]) { edges { node { $EXTERNAL_GROUP_FIELDS } } } }",
            variables = buildJsonObject { put("filter", filter); put("first", first) },
            responseKey = "externalGroupCollection",
        )

    private suspend fun tenantAssets(filter: JsonObject = buildJsonObject {}, first: Int = 10_000): JsonArray =
        databaseClient.queryRecords(
            document =
                "query TenantAssets(\$filter: TenantAssetFilter, \$first: Int) { " +
                    "tenantAssetCollection(filter: \$filter, first: \$first) { " +
                    "edges { node { $TENANT_ASSET_FIELDS } } } }",
            variables = buildJsonObject { put("filter", filter); put("first", first) },
            responseKey = "tenantAssetCollection",
        )

    private suspend fun tenantAssetPolicies(
        filter: JsonObject = buildJsonObject {},
        first: Int = 10_000,
    ): JsonArray =
        databaseClient.queryRecords(
            document =
                "query TenantAssetPolicies(\$filter: TenantAssetPolicyFilter, \$first: Int) { " +
                    "tenantAssetPolicyCollection(filter: \$filter, first: \$first) { " +
                    "edges { node { $TENANT_ASSET_POLICY_FIELDS } } } }",
            variables = buildJsonObject { put("filter", filter); put("first", first) },
            responseKey = "tenantAssetPolicyCollection",
        )

    /**
     * Set a user's admin status
     * Calls the set_user_admin PostgreSQL function
     * Only admins can call this (enforced by the database function)
     */
    suspend fun callSetUserAdmin(userId: String, isAdmin: Boolean) {
        databaseClient.execute(
            document =
                "mutation SetUserAdmin(\$targetUserId: UUID!, \$isAdmin: Boolean!) { " +
                    "setUserAdmin(targetUserId: \$targetUserId, isAdmin: \$isAdmin) }",
            variables = buildJsonObject {
                put("targetUserId", userId)
                put("isAdmin", isAdmin)
            },
            responseKey = "setUserAdmin",
        )
    }

    /**
     * Get a user by ID
     * Available to all authenticated users
     */
    suspend fun getUserById(userId: String): UserEntity? {
        val value =
            databaseClient.execute(
                document = "query GetUserById(\$userId: UUID!) { getUserByIdJson(userId: \$userId) }",
                variables = buildJsonObject { put("userId", userId) },
                responseKey = "getUserByIdJson",
            )
        // The RPC function returns a single user or empty array
        val users = json.decodeFromJsonElement<List<UserEntity>>(value)
        return users.firstOrNull()
    }

    /**
     * Get all users in the system
     * Only admins can call this
     */
    suspend fun getAllUsers(): List<UserEntity> {
        val value =
            databaseClient.execute(
                document = "query GetAllUsers { getAllUsersJson }",
                responseKey = "getAllUsersJson",
            )
        return json.decodeFromJsonElement(value)
    }

    /**
     * Search for users by email
     * Available to all authenticated users
     */
    suspend fun searchUsers(query: String): List<UserEntity> {
        // Call the PostgreSQL RPC function via HTTP
        val value =
            databaseClient.execute(
                document = "query SearchUsers(\$searchQuery: String!) { searchUsersJson(searchQuery: \$searchQuery) }",
                variables = buildJsonObject { put("searchQuery", query) },
                responseKey = "searchUsersJson",
            )
        return json.decodeFromJsonElement(value)
    }

    /**
     * Delete a user from the system
     * Only admins can call this
     */
    suspend fun deleteUser(userId: String): Boolean {
        databaseClient.execute(
            document = "mutation DeleteUser(\$userId: UUID!) { deleteUserById(userId: \$userId) }",
            variables = buildJsonObject { put("userId", userId) },
            responseKey = "deleteUserById",
        )
        return true
    }

    suspend fun getGroups(): List<com.example.services.CheckboxGroupEntity> {
        val records =
            databaseClient.queryRecords(
                document = "query Groups { groupCollection(first: 10000) { edges { node { $GROUP_FIELDS } } } }",
                responseKey = "groupCollection",
            )
        return json.decodeFromJsonElement(records)
    }

    suspend fun getVisibleGroupIds(): Set<String> {
        val records =
            databaseClient.queryRecords(
                document = "query VisibleGroups { groupCollection(first: 10000) { edges { node { uuidId } } } }",
                responseKey = "groupCollection",
            )
        return json.decodeFromJsonElement<List<Map<String, String>>>(records)
            .mapNotNull { it["_uuid_id"] }
            .toSet()
    }

    suspend fun getGroupById(groupId: String): com.example.services.CheckboxGroupEntity? {
        val records =
            databaseClient.queryRecords(
                document =
                    "query GroupById(\$filter: GroupFilter) { groupCollection(filter: \$filter, first: 1) { " +
                        "edges { node { $GROUP_FIELDS } } } }",
                variables = buildJsonObject { put("filter", equalityFilter("uuidId", groupId)) },
                responseKey = "groupCollection",
            )
        return json.decodeFromJsonElement<List<com.example.services.CheckboxGroupEntity>>(records).firstOrNull()
    }

    /**
     * Create a new group
     */
    suspend fun createGroup(
        name: String,
        description: String?,
        createdBy: String
    ): com.example.services.CheckboxGroupEntity {
        val records =
            databaseClient.mutationRecords(
                document =
                    "mutation CreateGroup(\$objects: [GroupInsertInput!]!) { " +
                        "insertIntoGroupCollection(objects: \$objects) { records { $GROUP_FIELDS } } }",
                variables = buildJsonObject {
                    put("objects", buildJsonArray {
                        add(buildJsonObject {
                            put("name", name)
                            if (description == null) put("description", JsonNull) else put("description", description)
                            put("createdBy", createdBy)
                        })
                    })
                },
                responseKey = "insertIntoGroupCollection",
            )
        val groups = json.decodeFromJsonElement<List<com.example.services.CheckboxGroupEntity>>(records)
        return groups.first()
    }

    /**
     * Get all members of a group
     */
    suspend fun getGroupMembers(groupId: String): List<com.example.services.GroupMemberEntity> {
        val records = groupMembers(equalityFilter("groupId", groupId))
        return json.decodeFromJsonElement(records)
    }

    suspend fun getGroupMemberById(memberId: String): com.example.services.GroupMemberEntity? {
        return json.decodeFromJsonElement<List<com.example.services.GroupMemberEntity>>(
            groupMembers(equalityFilter("uuidId", memberId), first = 1),
        ).firstOrNull()
    }

    suspend fun getGroupMembersForGroups(groupIds: List<String>): List<com.example.services.GroupMemberEntity> {
        if (groupIds.isEmpty()) return emptyList()
        val filter =
            buildJsonObject {
                put("groupId", buildJsonObject { put("in", buildJsonArray { groupIds.forEach { add(it) } }) })
            }
        return json.decodeFromJsonElement(groupMembers(filter))
    }

    suspend fun getGroupMembershipsForPerson(personId: String): List<com.example.services.GroupMemberEntity> {
        return json.decodeFromJsonElement(groupMembers(equalityFilter("personId", personId)))
    }

    /**
     * Hard-delete a group and its schema-owned dependent rows. Foreign-key
     * actions provide the transaction boundary in the database.
     */
    suspend fun deleteGroupAndDependencies(groupId: String) {
        // Provider memberships are owned by the group and are deleted by the
        // database's FK actions. Keep the external cleanup jobs separate: they
        // describe work for the provider API, not relational ownership.
        databaseClient.execute(
            document =
                "mutation DeleteGroup(\$filter: GroupFilter!, \$atMost: Int!) { " +
                    "deleteFromGroupCollection(filter: \$filter, atMost: \$atMost) { affectedCount } }",
            variables = mutationFilter(equalityFilter("uuidId", groupId)),
            responseKey = "deleteFromGroupCollection",
        )
    }

    suspend fun addGroupMember(groupId: String, personId: String): com.example.services.GroupMemberEntity {
        val records =
            databaseClient.mutationRecords(
                document =
                    "mutation AddGroupMember(\$objects: [GroupMemberInsertInput!]!) { " +
                        "insertIntoGroupMemberCollection(objects: \$objects) { records { $GROUP_MEMBER_FIELDS } } }",
                variables = buildJsonObject {
                    put("objects", buildJsonArray {
                        add(buildJsonObject { put("groupId", groupId); put("personId", personId) })
                    })
                },
                responseKey = "insertIntoGroupMemberCollection",
            )
        return json.decodeFromJsonElement<List<com.example.services.GroupMemberEntity>>(records).first()
    }

    suspend fun removeGroupMember(groupId: String, personId: String): Boolean {
        val filter = buildJsonObject {
            put("groupId", buildJsonObject { put("eq", groupId) })
            put("personId", buildJsonObject { put("eq", personId) })
        }
        databaseClient.execute(
            document =
                "mutation RemoveGroupMember(\$filter: GroupMemberFilter!, \$atMost: Int!) { " +
                    "deleteFromGroupMemberCollection(filter: \$filter, atMost: \$atMost) { affectedCount } }",
            variables = mutationFilter(filter),
            responseKey = "deleteFromGroupMemberCollection",
        )
        return true
    }

    suspend fun getPersonsByAuthUserId(authUserIds: List<String>): List<com.example.services.PersonEntity> {
        if (authUserIds.isEmpty()) return emptyList()
        val filter =
            buildJsonObject {
                put("authUserId", buildJsonObject { put("in", buildJsonArray { authUserIds.forEach { add(it) } }) })
            }
        return json.decodeFromJsonElement(persons(filter))
    }

    suspend fun getPersonById(personId: String): com.example.services.PersonEntity? {
        return json.decodeFromJsonElement<List<com.example.services.PersonEntity>>(
            persons(equalityFilter("uuidId", personId), first = 1),
        ).firstOrNull()
    }

    suspend fun getPersonsByIds(personIds: List<String>): List<com.example.services.PersonEntity> {
        if (personIds.isEmpty()) return emptyList()
        val filter =
            buildJsonObject {
                put("uuidId", buildJsonObject { put("in", buildJsonArray { personIds.forEach { add(it) } }) })
            }
        return json.decodeFromJsonElement(persons(filter))
    }

    suspend fun upsertPerson(
        authUserId: String? = null,
        displayName: String? = null,
        email: String? = null,
    ): com.example.services.PersonEntity {
        val values = buildJsonObject {
            authUserId?.let { put("authUserId", it) }
            displayName?.let { put("displayName", it) }
            email?.let { put("email", it) }
        }
        if (authUserId != null) {
            val existing =
                json.decodeFromJsonElement<List<com.example.services.PersonEntity>>(
                    persons(equalityFilter("authUserId", authUserId), first = 1),
                ).firstOrNull()
            if (existing != null) return updatePersonFields(equalityFilter("uuidId", existing.id), values)
        }
        return insertPerson(values)
    }

    suspend fun upsertPersonByEmail(email: String, displayName: String): com.example.services.PersonEntity {
        // Check if a person already exists for this email
        val existingList =
            json.decodeFromJsonElement<List<com.example.services.PersonEntity>>(
                persons(equalityFilter("email", email), first = 1),
            )
        if (existingList.isNotEmpty()) {
            return updatePersonFields(
                equalityFilter("uuidId", existingList.first().id),
                buildJsonObject { put("displayName", displayName) },
            )
        }
        return insertPerson(buildJsonObject { put("displayName", displayName); put("email", email) })
    }

    suspend fun createPerson(displayName: String, email: String?): com.example.services.PersonEntity {
        return insertPerson(
            buildJsonObject {
                put("displayName", displayName)
                email?.let { put("email", it) }
            },
        )
    }

    suspend fun updatePerson(personId: String, displayName: String, email: String?): com.example.services.PersonEntity {
        return updatePersonFields(
            equalityFilter("uuidId", personId),
            buildJsonObject {
                put("displayName", displayName)
                if (email == null) put("email", JsonNull) else put("email", email)
            },
        )
    }

    suspend fun deletePerson(personId: String): Boolean {
        // Dependent rows (group_members, external_identities, onboarding_requests)
        // are handled by ON DELETE CASCADE on their person_id FK.
        deleteByUuid("Person", "PersonFilter", "Person", personId)
        return true
    }

    suspend fun removeExternalIdentity(identityId: String): Boolean {
        deleteByUuid("ExternalIdentity", "ExternalIdentityFilter", "ExternalIdentity", identityId)
        return true
    }

    suspend fun getAllPersons(): List<com.example.services.PersonEntity> {
        return json.decodeFromJsonElement(persons(ordered = true))
    }

    suspend fun linkPersonToAuthUser(personId: String, authUserId: String): com.example.services.PersonEntity {
        return updatePersonFields(
            equalityFilter("uuidId", personId),
            buildJsonObject { put("authUserId", authUserId) },
        )
    }

    suspend fun mergePersons(targetPersonId: String, sourcePersonId: String): Boolean {
        // Re-parent all memberships from source to target
        databaseClient.execute(
            document =
                "mutation ReparentMemberships(\$set: GroupMemberUpdateInput!, \$filter: GroupMemberFilter!, " +
                    "\$atMost: Int!) { updateGroupMemberCollection(set: \$set, filter: \$filter, " +
                    "atMost: \$atMost) { affectedCount } }",
            variables = buildJsonObject {
                put("set", buildJsonObject { put("personId", targetPersonId) })
                put("filter", equalityFilter("personId", sourcePersonId))
                put("atMost", 1_000_000)
            },
            responseKey = "updateGroupMemberCollection",
        )
        // Re-parent all external identities from source to target
        databaseClient.execute(
            document =
                "mutation ReparentIdentities(\$set: ExternalIdentityUpdateInput!, " +
                    "\$filter: ExternalIdentityFilter!, \$atMost: Int!) { " +
                    "updateExternalIdentityCollection(set: \$set, filter: \$filter, atMost: \$atMost) { " +
                    "affectedCount } }",
            variables = buildJsonObject {
                put("set", buildJsonObject { put("personId", targetPersonId) })
                put("filter", equalityFilter("personId", sourcePersonId))
                put("atMost", 1_000_000)
            },
            responseKey = "updateExternalIdentityCollection",
        )
        // Delete the now-empty source person
        deleteByUuid("Person", "PersonFilter", "Person", sourcePersonId)
        return true
    }

    suspend fun updateGroupStatus(groupId: String, status: String): com.example.services.CheckboxGroupEntity {
        return updateGroupFields(groupId, buildJsonObject { put("status", status) })
    }

    suspend fun updateGroup(groupId: String, name: String, description: String?): com.example.services.CheckboxGroupEntity {
        return updateGroupFields(
            groupId,
            buildJsonObject {
                put("name", name)
                if (description == null) put("description", JsonNull) else put("description", description)
            },
        )
    }

    // -------------------------------------------------------------------------
    // ViaAccess: ExternalGroups (formerly "assets")
    // -------------------------------------------------------------------------

    suspend fun getExternalGroups(tenantName: String? = null): List<com.example.services.ExternalGroupEntity> {
        val filter = tenantName?.let { equalityFilter("tenantName", it) } ?: buildJsonObject {}
        return json.decodeFromJsonElement(externalGroups(filter))
    }

    suspend fun getExternalGroupById(id: String): com.example.services.ExternalGroupEntity? {
        return json.decodeFromJsonElement<List<com.example.services.ExternalGroupEntity>>(
            externalGroups(equalityFilter("uuidId", id), first = 1),
        ).firstOrNull()
    }

    suspend fun createExternalGroup(
        groupType: String,
        tenantName: String,
        externalId: String,
        name: String
    ): com.example.services.ExternalGroupEntity {
        val records =
            databaseClient.mutationRecords(
                document =
                    "mutation CreateExternalGroup(\$objects: [ExternalGroupInsertInput!]!) { " +
                        "insertIntoExternalGroupCollection(objects: \$objects) { " +
                        "records { $EXTERNAL_GROUP_FIELDS } } }",
                variables = buildJsonObject {
                    put("objects", buildJsonArray {
                        add(buildJsonObject {
                            put("groupType", groupType)
                            put("tenantName", tenantName)
                            put("externalId", externalId)
                            put("name", name)
                        })
                    })
                },
                responseKey = "insertIntoExternalGroupCollection",
            )
        return json.decodeFromJsonElement<List<com.example.services.ExternalGroupEntity>>(records).first()
    }

    suspend fun deleteExternalGroup(id: String) {
        deleteByUuid("ExternalGroup", "ExternalGroupFilter", "ExternalGroup", id)
    }

    suspend fun setExternalGroupRequestable(id: String, requestable: Boolean): com.example.services.ExternalGroupEntity {
        val records =
            databaseClient.mutationRecords(
                document =
                    "mutation SetExternalGroupRequestable(\$set: ExternalGroupUpdateInput!, " +
                        "\$filter: ExternalGroupFilter!, \$atMost: Int!) { " +
                        "updateExternalGroupCollection(set: \$set, filter: \$filter, atMost: \$atMost) { " +
                        "records { $EXTERNAL_GROUP_FIELDS } } }",
                variables = buildJsonObject {
                    put("set", buildJsonObject { put("requestable", requestable) })
                    put("filter", equalityFilter("uuidId", id))
                    put("atMost", 1)
                },
                responseKey = "updateExternalGroupCollection",
            )
        return json.decodeFromJsonElement<List<com.example.services.ExternalGroupEntity>>(records).first()
    }

    suspend fun insertAuditEvent(actorId: String, eventType: String, targetType: String, targetId: String, after: String? = null) {
        databaseClient.execute(
            document =
                "mutation InsertAuditEvent(\$objects: [AuditEventsInsertInput!]!) { " +
                    "insertIntoAuditEventsCollection(objects: \$objects) { affectedCount } }",
            variables = buildJsonObject {
                put("objects", buildJsonArray {
                    add(buildJsonObject {
                        put("actorId", actorId)
                        put("eventType", eventType)
                        put("targetType", targetType)
                        put("targetId", targetId)
                        if (after == null) put("after", JsonNull) else put("after", after)
                    })
                })
            },
            responseKey = "insertIntoAuditEventsCollection",
        )
    }

    // -------------------------------------------------------------------------
    // ViaAccess: TenantAssets
    // -------------------------------------------------------------------------

    suspend fun getTenantAssets(): List<com.example.services.TenantAssetEntity> {
        return json.decodeFromJsonElement(tenantAssets())
    }

    suspend fun getTenantAssetByName(tenantName: String): com.example.services.TenantAssetEntity? {
        return json.decodeFromJsonElement<List<com.example.services.TenantAssetEntity>>(
            tenantAssets(equalityFilter("tenantName", tenantName), first = 1),
        ).firstOrNull()
    }

    suspend fun getTenantAssetById(id: String): com.example.services.TenantAssetEntity? {
        return json.decodeFromJsonElement<List<com.example.services.TenantAssetEntity>>(
            tenantAssets(equalityFilter("uuidId", id), first = 1),
        ).firstOrNull()
    }

    suspend fun getTenantAssetPolicies(tenantAssetId: String): List<com.example.services.TenantAssetPolicyEntity> {
        return json.decodeFromJsonElement(tenantAssetPolicies(equalityFilter("tenantAssetId", tenantAssetId)))
    }

    suspend fun getTenantAssetPolicyById(id: String): com.example.services.TenantAssetPolicyEntity? {
        return json.decodeFromJsonElement<List<com.example.services.TenantAssetPolicyEntity>>(
            tenantAssetPolicies(equalityFilter("uuidId", id), first = 1),
        ).firstOrNull()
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
        val records =
            databaseClient.mutationRecords(
                document =
                    "mutation CreateTenantAssetPolicy(\$objects: [TenantAssetPolicyInsertInput!]!) { " +
                        "insertIntoTenantAssetPolicyCollection(objects: \$objects) { " +
                        "records { $TENANT_ASSET_POLICY_FIELDS } } }",
                variables = buildJsonObject {
                    put("objects", buildJsonArray {
                        add(buildJsonObject {
                            put("tenantAssetId", tenantAssetId)
                            put("groupId", groupId)
                            put("permission", permission)
                        })
                    })
                },
                responseKey = "insertIntoTenantAssetPolicyCollection",
            )
        return json.decodeFromJsonElement<List<com.example.services.TenantAssetPolicyEntity>>(records).first()
    }

    suspend fun deleteTenantAssetPolicy(id: String): Boolean {
        deleteByUuid("TenantAssetPolicy", "TenantAssetPolicyFilter", "TenantAssetPolicy", id)
        return true
    }

    private suspend fun updateExternalGroupAccess(id: String, body: String) {
        databaseClient.patch("external_group_accesses") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("_uuid_id", "eq.$id")
            contentType(ContentType.Application.Json)
            setBody(body)
        }
    }

    private suspend fun updateExternalGroupAccessesForExternalGroup(externalGroupId: String, body: String) {
        databaseClient.patch("external_group_accesses") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("external_group_id", "eq.$externalGroupId")
            contentType(ContentType.Application.Json)
            setBody(body)
        }
    }

    // -------------------------------------------------------------------------
    // ViaAccess: GitHub team groups and memberships
    // -------------------------------------------------------------------------

    suspend fun getGitHubTeamGroups(): List<Pair<com.example.services.ExternalGroupEntity, com.example.services.GitHubTeamGroupEntity>> {
        val groups = getExternalGroups("github").filter { it.group_type == "GITHUB_TEAM" }
        return groups.mapNotNull { group ->
            val response: DatabaseResponse = databaseClient.get("github_team_groups") {
                header("Authorization", "Bearer $accessToken")
                header("apikey", supabaseKey)
                parameter("select", "*")
                parameter("id", "eq.${group.id}")
            }
            val detail = json.decodeFromString<List<com.example.services.GitHubTeamGroupEntity>>(response.bodyAsText()).firstOrNull()
            detail?.let { group to it }
        }
    }

    suspend fun createGitHubTeamGroup(org: String, slug: String, name: String): Pair<com.example.services.ExternalGroupEntity, com.example.services.GitHubTeamGroupEntity> {
        val externalId = "$org/$slug"
        val group = createExternalGroup("GITHUB_TEAM", "github", externalId, name)
        val response: DatabaseResponse = databaseClient.post("github_team_groups") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody("""{"id":"${group.id}","org":"$org","slug":"$slug"}""")
        }
        val detail = json.decodeFromString<List<com.example.services.GitHubTeamGroupEntity>>(response.bodyAsText()).first()
        return group to detail
    }

    suspend fun getGitHubOrgGroups(): List<Pair<com.example.services.ExternalGroupEntity, com.example.services.GitHubOrgGroupEntity>> {
        val groups = getExternalGroups("github").filter { it.group_type == "GITHUB_ORG" }
        return groups.mapNotNull { group ->
            val response: DatabaseResponse = databaseClient.get("github_org_groups") {
                header("Authorization", "Bearer $accessToken")
                header("apikey", supabaseKey)
                parameter("select", "*")
                parameter("id", "eq.${group.id}")
            }
            val detail = json.decodeFromString<List<com.example.services.GitHubOrgGroupEntity>>(response.bodyAsText()).firstOrNull()
            detail?.let { group to it }
        }
    }

    suspend fun createGitHubOrgGroup(org: String, name: String): Pair<com.example.services.ExternalGroupEntity, com.example.services.GitHubOrgGroupEntity> {
        val group = createExternalGroup("GITHUB_ORG", "github", org, name)
        val response: DatabaseResponse = databaseClient.post("github_org_groups") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody("""{"id":"${group.id}","org":${json.encodeToString(org)}}""")
        }
        val detail = json.decodeFromString<List<com.example.services.GitHubOrgGroupEntity>>(response.bodyAsText()).first()
        return group to detail
    }

    suspend fun getGitHubTeamMembershipsByGroup(externalGroupId: String): List<com.example.services.GitHubTeamMembershipEntity> {
        val response: DatabaseResponse = databaseClient.get("github_team_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "*")
            parameter("external_group_id", "eq.$externalGroupId")
        }
        return json.decodeFromString(response.bodyAsText())
    }

    suspend fun createGitHubTeamMembership(externalGroupId: String, groupId: String, permission: String): com.example.services.GitHubTeamMembershipEntity {
        val policyResponse: DatabaseResponse = databaseClient.post("external_group_accesses") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody("""{"policy_type":"GITHUB_TEAM","group_id":"$groupId","external_group_id":"$externalGroupId","permission":"$permission","sync_status":"PENDING"}""")
        }
        val policyId = json.decodeFromString<List<com.example.services.ExternalGroupAccessEntity>>(policyResponse.bodyAsText()).first().id

        val response: DatabaseResponse = databaseClient.post("github_team_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody("""{"id":"$policyId","external_group_id":"$externalGroupId","group_id":"$groupId","permission":"$permission"}""")
        }
        return json.decodeFromString<List<com.example.services.GitHubTeamMembershipEntity>>(response.bodyAsText()).first()
    }

    suspend fun upsertGitHubTeamMembership(externalGroupId: String, groupId: String, permission: String): com.example.services.GitHubTeamMembershipEntity {
        val existing = getGitHubTeamMembershipsByGroup(externalGroupId).firstOrNull { it.group_id == groupId }
        if (existing != null) {
            val response: DatabaseResponse = databaseClient.patch("github_team_memberships") {
                header("Authorization", "Bearer $accessToken")
                header("apikey", supabaseKey)
                header("Prefer", "return=representation")
                parameter("id", "eq.${existing.id}")
                parameter("select", "*")
                contentType(ContentType.Application.Json)
                setBody("""{"permission":"$permission"}""")
            }
            updateExternalGroupAccess(existing.id, """{"permission":"$permission"}""")
            return json.decodeFromString<List<com.example.services.GitHubTeamMembershipEntity>>(response.bodyAsText())
                .firstOrNull() ?: existing.copy(permission = permission)
        }
        return createGitHubTeamMembership(externalGroupId, groupId, permission)
    }

    suspend fun deleteGitHubTeamMembership(id: String): Boolean {
        databaseClient.delete("external_group_accesses") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("_uuid_id", "eq.$id")
        }
        return true
    }

    // -------------------------------------------------------------------------
    // ViaAccess: Asana project groups and memberships
    // -------------------------------------------------------------------------

    suspend fun getAsanaProjectGroups(): List<Pair<com.example.services.ExternalGroupEntity, com.example.services.AsanaProjectGroupEntity>> {
        val groups = getExternalGroups("asana").filter { it.group_type == "ASANA_PROJECT" }
        return groups.mapNotNull { group ->
            val response: DatabaseResponse = databaseClient.get("asana_project_groups") {
                header("Authorization", "Bearer $accessToken")
                header("apikey", supabaseKey)
                parameter("select", "*")
                parameter("id", "eq.${group.id}")
            }
            val detail = json.decodeFromString<List<com.example.services.AsanaProjectGroupEntity>>(response.bodyAsText()).firstOrNull()
            detail?.let { group to it }
        }
    }

    suspend fun getAsanaProjectGroupById(id: String): Pair<com.example.services.ExternalGroupEntity, com.example.services.AsanaProjectGroupEntity>? {
        val group = getExternalGroupById(id) ?: return null
        val response: DatabaseResponse = databaseClient.get("asana_project_groups") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "*")
            parameter("id", "eq.$id")
        }
        val detail = json.decodeFromString<List<com.example.services.AsanaProjectGroupEntity>>(response.bodyAsText()).firstOrNull()
            ?: return null
        return group to detail
    }

    suspend fun createAsanaProjectGroup(gid: String, name: String): Pair<com.example.services.ExternalGroupEntity, com.example.services.AsanaProjectGroupEntity> {
        val group = createExternalGroup("ASANA_PROJECT", "asana", gid, name)
        val response: DatabaseResponse = databaseClient.post("asana_project_groups") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody("""{"id":"${group.id}","gid":"$gid"}""")
        }
        val detail = json.decodeFromString<List<com.example.services.AsanaProjectGroupEntity>>(response.bodyAsText()).first()
        return group to detail
    }

    suspend fun getAsanaProjectMembershipsByGroup(externalGroupId: String): List<com.example.services.AsanaProjectMembershipEntity> {
        val response: DatabaseResponse = databaseClient.get("asana_project_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "*")
            parameter("external_group_id", "eq.$externalGroupId")
        }
        return json.decodeFromString(response.bodyAsText())
    }

    suspend fun createAsanaProjectMembership(externalGroupId: String, groupId: String, permission: String): com.example.services.AsanaProjectMembershipEntity {
        val policyResponse: DatabaseResponse = databaseClient.post("external_group_accesses") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody("""{"policy_type":"ASANA_PROJECT","group_id":"$groupId","external_group_id":"$externalGroupId","permission":"$permission","sync_status":"PENDING"}""")
        }
        val policyId = json.decodeFromString<List<com.example.services.ExternalGroupAccessEntity>>(policyResponse.bodyAsText()).first().id

        val response: DatabaseResponse = databaseClient.post("asana_project_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody("""{"id":"$policyId","external_group_id":"$externalGroupId","group_id":"$groupId","permission":"$permission"}""")
        }
        return json.decodeFromString<List<com.example.services.AsanaProjectMembershipEntity>>(response.bodyAsText()).first()
    }

    suspend fun upsertAsanaProjectMembership(externalGroupId: String, groupId: String, permission: String): com.example.services.AsanaProjectMembershipEntity {
        val existing = getAsanaProjectMembershipsByGroup(externalGroupId).firstOrNull { it.group_id == groupId }
        if (existing != null) {
            val response: DatabaseResponse = databaseClient.patch("asana_project_memberships") {
                header("Authorization", "Bearer $accessToken")
                header("apikey", supabaseKey)
                header("Prefer", "return=representation")
                parameter("id", "eq.${existing.id}")
                contentType(ContentType.Application.Json)
                setBody("""{"permission":"$permission"}""")
            }
            updateExternalGroupAccess(existing.id, """{"permission":"$permission"}""")
            return json.decodeFromString<List<com.example.services.AsanaProjectMembershipEntity>>(response.bodyAsText()).first()
        }
        return createAsanaProjectMembership(externalGroupId, groupId, permission)
    }

    suspend fun deleteAsanaProjectMembership(id: String): Boolean {
        databaseClient.delete("external_group_accesses") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("_uuid_id", "eq.$id")
        }
        return true
    }

    // -------------------------------------------------------------------------
    // ViaAccess: Discord server groups and memberships
    // -------------------------------------------------------------------------

    suspend fun getDiscordOrgGroups(): List<Pair<com.example.services.ExternalGroupEntity, com.example.services.DiscordOrgGroupEntity>> {
        val groups = getExternalGroups("discord").filter { it.group_type == "DISCORD_ORG" }
        return groups.mapNotNull { group ->
            val response: DatabaseResponse = databaseClient.get("discord_org_groups") {
                header("Authorization", "Bearer $accessToken")
                header("apikey", supabaseKey)
                parameter("select", "*")
                parameter("id", "eq.${group.id}")
            }
            val detail = json.decodeFromString<List<com.example.services.DiscordOrgGroupEntity>>(response.bodyAsText()).firstOrNull()
            detail?.let { group to it }
        }
    }

    suspend fun createDiscordOrgGroup(guildId: String, guildName: String): Pair<com.example.services.ExternalGroupEntity, com.example.services.DiscordOrgGroupEntity> {
        val group = createExternalGroup("DISCORD_ORG", "discord", guildId, guildName)
        val response: DatabaseResponse = databaseClient.post("discord_org_groups") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody("""{"id":"${group.id}","guild_id":${json.encodeToString(guildId)},"guild_name":${json.encodeToString(guildName)}}""")
        }
        val detail = json.decodeFromString<List<com.example.services.DiscordOrgGroupEntity>>(response.bodyAsText()).first()
        return group to detail
    }

    suspend fun getDiscordOrgMembershipsByGroup(externalGroupId: String): List<com.example.services.DiscordOrgMembershipEntity> {
        val response: DatabaseResponse = databaseClient.get("discord_org_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "*")
            parameter("external_group_id", "eq.$externalGroupId")
        }
        return json.decodeFromString(response.bodyAsText())
    }

    suspend fun createDiscordOrgMembership(externalGroupId: String, groupId: String, permission: String): com.example.services.DiscordOrgMembershipEntity {
        val policyResponse: DatabaseResponse = databaseClient.post("external_group_accesses") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody("""{"policy_type":"DISCORD_ORG","group_id":"$groupId","external_group_id":"$externalGroupId","permission":"$permission","sync_status":"PENDING"}""")
        }
        val policyId = json.decodeFromString<List<com.example.services.ExternalGroupAccessEntity>>(policyResponse.bodyAsText()).first().id

        val response: DatabaseResponse = databaseClient.post("discord_org_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody("""{"id":"$policyId","external_group_id":"$externalGroupId","group_id":"$groupId","permission":"$permission"}""")
        }
        return json.decodeFromString<List<com.example.services.DiscordOrgMembershipEntity>>(response.bodyAsText()).first()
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
        databaseClient.delete("external_group_accesses") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("_uuid_id", "eq.$id")
        }
        return true
    }

    suspend fun getDiscordOrgMembershipById(id: String): com.example.services.DiscordOrgMembershipEntity? {
        val response: DatabaseResponse = databaseClient.get("discord_org_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "*")
            parameter("id", "eq.$id")
        }
        return json.decodeFromString<List<com.example.services.DiscordOrgMembershipEntity>>(response.bodyAsText()).firstOrNull()
    }

    suspend fun updateDiscordMembershipSyncStatus(externalGroupId: String, syncStatus: String) {
        databaseClient.patch("discord_org_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("external_group_id", "eq.$externalGroupId")
            contentType(ContentType.Application.Json)
            setBody("""{"sync_status":"$syncStatus"}""")
        }
        updateExternalGroupAccessesForExternalGroup(externalGroupId, """{"sync_status":"$syncStatus"}""")
    }

    // ── Discord server roles ────────────────────────────────────────────────────

    suspend fun getDiscordServerRoleGroups(): List<Pair<com.example.services.ExternalGroupEntity, com.example.services.DiscordServerRoleGroupEntity>> {
        val groups = getExternalGroups("discord").filter { it.group_type == "DISCORD_SERVER_ROLE" }
        return groups.mapNotNull { group ->
            val response: DatabaseResponse = databaseClient.get("discord_server_role_groups") {
                header("Authorization", "Bearer $accessToken")
                header("apikey", supabaseKey)
                parameter("select", "*")
                parameter("external_group_id", "eq.${group.id}")
            }
            val detail = json.decodeFromString<List<com.example.services.DiscordServerRoleGroupEntity>>(response.bodyAsText()).firstOrNull()
            detail?.let { group to it }
        }
    }

    /** Looks up a Discord role group by the id of the ExternalGroup it backs (not its own row id). */
    suspend fun getDiscordServerRoleGroupById(externalGroupId: String): com.example.services.DiscordServerRoleGroupEntity? {
        val response: DatabaseResponse = databaseClient.get("discord_server_role_groups") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "*")
            parameter("external_group_id", "eq.$externalGroupId")
            parameter("limit", "1")
        }
        return json.decodeFromString<List<com.example.services.DiscordServerRoleGroupEntity>>(response.bodyAsText()).firstOrNull()
    }

    suspend fun getDiscordServerRoleGroupsByServer(serverId: String): List<Pair<com.example.services.ExternalGroupEntity, com.example.services.DiscordServerRoleGroupEntity>> {
        val response: DatabaseResponse = databaseClient.get("discord_server_role_groups") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "*")
            parameter("server_id", "eq.$serverId")
        }
        val details = json.decodeFromString<List<com.example.services.DiscordServerRoleGroupEntity>>(response.bodyAsText())
        return details.mapNotNull { detail ->
            val group = getExternalGroupById(detail.external_group_id)
            group?.let { it to detail }
        }
    }

    suspend fun createDiscordServerRoleGroup(serverId: String, roleId: String, roleName: String): Pair<com.example.services.ExternalGroupEntity, com.example.services.DiscordServerRoleGroupEntity> {
        val group = createExternalGroup("DISCORD_SERVER_ROLE", "discord", roleId, roleName)
        val response: DatabaseResponse = databaseClient.post("discord_server_role_groups") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody("""{"external_group_id":"${group.id}","server_id":${json.encodeToString(serverId)},"role_id":${json.encodeToString(roleId)},"role_name":${json.encodeToString(roleName)}}""")
        }
        val detail = json.decodeFromString<List<com.example.services.DiscordServerRoleGroupEntity>>(response.bodyAsText()).first()
        return group to detail
    }

    suspend fun getDiscordServerRoleMembershipsByGroup(externalGroupId: String): List<com.example.services.DiscordServerRoleMembershipEntity> {
        val response: DatabaseResponse = databaseClient.get("discord_server_role_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "*")
            parameter("external_group_id", "eq.$externalGroupId")
        }
        return json.decodeFromString(response.bodyAsText())
    }

    suspend fun getDiscordServerRoleMembershipById(id: String): com.example.services.DiscordServerRoleMembershipEntity? {
        val response: DatabaseResponse = databaseClient.get("discord_server_role_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "*")
            parameter("id", "eq.$id")
        }
        return json.decodeFromString<List<com.example.services.DiscordServerRoleMembershipEntity>>(response.bodyAsText()).firstOrNull()
    }

    suspend fun createDiscordServerRoleMembership(externalGroupId: String, groupId: String): com.example.services.DiscordServerRoleMembershipEntity {
        val policyResponse: DatabaseResponse = databaseClient.post("external_group_accesses") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody("""{"policy_type":"DISCORD_SERVER_ROLE","group_id":"$groupId","external_group_id":"$externalGroupId","permission":"MEMBER","sync_status":"PENDING"}""")
        }
        val policyId = json.decodeFromString<List<com.example.services.ExternalGroupAccessEntity>>(policyResponse.bodyAsText()).first().id
        val response: DatabaseResponse = databaseClient.post("discord_server_role_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody("""{"id":"$policyId","external_group_id":"$externalGroupId","group_id":"$groupId","permission":"MEMBER"}""")
        }
        return json.decodeFromString<List<com.example.services.DiscordServerRoleMembershipEntity>>(response.bodyAsText()).first()
    }

    suspend fun deleteDiscordServerRoleMembership(id: String): Boolean {
        databaseClient.delete("external_group_accesses") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("_uuid_id", "eq.$id")
        }
        return true
    }

    suspend fun updateDiscordServerRoleMembershipSyncStatus(externalGroupId: String, syncStatus: String) {
        databaseClient.patch("discord_server_role_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("external_group_id", "eq.$externalGroupId")
            contentType(ContentType.Application.Json)
            setBody("""{"sync_status":"$syncStatus"}""")
        }
        updateExternalGroupAccessesForExternalGroup(externalGroupId, """{"sync_status":"$syncStatus"}""")
    }

    // -------------------------------------------------------------------------
    // ViaAccess: Google Workspace org groups and memberships
    // -------------------------------------------------------------------------

    suspend fun getGoogleOrgGroups(): List<Pair<com.example.services.ExternalGroupEntity, com.example.services.GoogleOrgGroupEntity>> {
        val groups = getExternalGroups("google").filter { it.group_type == "GOOGLE_ORG" }
        return groups.mapNotNull { group ->
            val response: DatabaseResponse = databaseClient.get("google_org_groups") {
                header("Authorization", "Bearer $accessToken")
                header("apikey", supabaseKey)
                parameter("select", "*")
                parameter("id", "eq.${group.id}")
            }
            val detail = json.decodeFromString<List<com.example.services.GoogleOrgGroupEntity>>(response.bodyAsText()).firstOrNull()
            detail?.let { group to it }
        }
    }

    suspend fun createGoogleOrgGroup(domain: String, name: String): Pair<com.example.services.ExternalGroupEntity, com.example.services.GoogleOrgGroupEntity> {
        val group = createExternalGroup("GOOGLE_ORG", "google", domain, name)
        val response: DatabaseResponse = databaseClient.post("google_org_groups") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody("""{"id":"${group.id}","domain":${json.encodeToString(domain)}}""")
        }
        val detail = json.decodeFromString<List<com.example.services.GoogleOrgGroupEntity>>(response.bodyAsText()).first()
        return group to detail
    }

    suspend fun getGoogleOrgMembershipsByGroup(externalGroupId: String): List<com.example.services.GoogleOrgMembershipEntity> {
        val response: DatabaseResponse = databaseClient.get("google_org_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "*")
            parameter("external_group_id", "eq.$externalGroupId")
        }
        return json.decodeFromString(response.bodyAsText())
    }

    suspend fun createGoogleOrgMembership(externalGroupId: String, groupId: String, permission: String): com.example.services.GoogleOrgMembershipEntity {
        val policyResponse: DatabaseResponse = databaseClient.post("external_group_accesses") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody("""{"policy_type":"GOOGLE_ORG","group_id":"$groupId","external_group_id":"$externalGroupId","permission":"$permission","sync_status":"PENDING"}""")
        }
        val policyId = json.decodeFromString<List<com.example.services.ExternalGroupAccessEntity>>(policyResponse.bodyAsText()).first().id

        val response: DatabaseResponse = databaseClient.post("google_org_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody("""{"id":"$policyId","external_group_id":"$externalGroupId","group_id":"$groupId","permission":"$permission"}""")
        }
        return json.decodeFromString<List<com.example.services.GoogleOrgMembershipEntity>>(response.bodyAsText()).first()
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
        databaseClient.delete("external_group_accesses") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("_uuid_id", "eq.$id")
        }
        return true
    }

    suspend fun getGoogleOrgMembershipById(id: String): com.example.services.GoogleOrgMembershipEntity? {
        val response: DatabaseResponse = databaseClient.get("google_org_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "*")
            parameter("id", "eq.$id")
        }
        return json.decodeFromString<List<com.example.services.GoogleOrgMembershipEntity>>(response.bodyAsText()).firstOrNull()
    }

    suspend fun updateGoogleMembershipSyncStatus(externalGroupId: String, syncStatus: String) {
        databaseClient.patch("google_org_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("external_group_id", "eq.$externalGroupId")
            contentType(ContentType.Application.Json)
            setBody("""{"sync_status":"$syncStatus"}""")
        }
        updateExternalGroupAccessesForExternalGroup(externalGroupId, """{"sync_status":"$syncStatus"}""")
    }

    // -------------------------------------------------------------------------
    // ViaAccess: Sync jobs
    // -------------------------------------------------------------------------

    /**
     * Atomically claim the next runnable sync job by issuing a conditional PATCH that
     * transitions status → RUNNING and returns the updated row.
     *
     * "Runnable" means:
     *   - status = PENDING (never started, or reset from a terminal state), OR
     *   - status = FAILED and next_retry_at is null or in the past (retry-eligible)
     *
     * The filtered update acts as a compare-and-swap: it will only
     * update a row whose status still matches the filter at the moment the DB processes
     * the request. If two workers race, only one PATCH will find a matching row; the
     * other gets an empty 200 and returns null, safely skipping the job.
     */
    suspend fun claimNextSyncJob(): com.example.services.SyncJobEntity? {
        val now = java.time.Instant.now().toString()
        val idColumn = idColumn("sync_jobs")

        // Step 1: find the oldest runnable job id (read-only, no race here — claim happens next).
        val selectResponse: DatabaseResponse = databaseClient.get("sync_jobs") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "_uuid_id")
            parameter("status", "in.(PENDING,FAILED)")
            parameter("or", "(next_retry_at.is.null,next_retry_at.lte.$now)")
            parameter("order", "created_at.asc")
            parameter("limit", "1")
        }
        val candidateId = json.decodeFromString<List<Map<String, String>>>(selectResponse.bodyAsText())
            .firstOrNull()?.get("_uuid_id") ?: return null

        // Step 2: atomically claim by patching status=RUNNING where id=<id> AND status IN (PENDING,FAILED).
        // If another worker already claimed it the status won't match and we get an empty result.
        val claimResponse: DatabaseResponse = databaseClient.patch("sync_jobs") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            parameter("_uuid_id", "eq.$candidateId")
            parameter("status", "in.(PENDING,FAILED)")
            contentType(ContentType.Application.Json)
            setBody("""{"status":"RUNNING","next_retry_at":null}""")
        }
        return json.decodeFromString<List<com.example.services.SyncJobEntity>>(claimResponse.bodyAsText()).firstOrNull()
    }

    suspend fun getSyncJobById(id: String): com.example.services.SyncJobEntity? {
        val idColumn = idColumn("sync_jobs")
        val response: DatabaseResponse = databaseClient.get("sync_jobs") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "*")
            parameter("_uuid_id", "eq.$id")
        }
        return json.decodeFromString<List<com.example.services.SyncJobEntity>>(response.bodyAsText()).firstOrNull()
    }

    suspend fun getGroupIdsWithMembershipsOnExternalGroup(externalGroupId: String): List<String> {
        val groupIds = mutableSetOf<String>()
        for (table in listOf("github_team_memberships", "asana_project_memberships", "discord_org_memberships", "google_org_memberships")) {
            val response: DatabaseResponse = databaseClient.get("$table") {
                header("Authorization", "Bearer $accessToken")
                header("apikey", supabaseKey)
                parameter("select", "group_id")
                parameter("external_group_id", "eq.$externalGroupId")
            }
            json.decodeFromString<List<Map<String, String>>>(response.bodyAsText())
                .mapNotNull { it["group_id"] }
                .forEach { groupIds.add(it) }
        }
        return groupIds.toList()
    }

    suspend fun getServerIdsWithStalePendingRoleMemberships(): List<String> {
        // Find all discord role memberships stuck in PENDING with no active server reconcile job.
        val response: DatabaseResponse = databaseClient.get("discord_server_role_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "external_group_id")
            parameter("sync_status", "eq.PENDING")
        }
        val roleGroupIds = json.decodeFromString<List<Map<String, String>>>(response.bodyAsText())
            .mapNotNull { it["external_group_id"] }
            .toSet()
        if (roleGroupIds.isEmpty()) return emptyList()

        // Map role external_group_id -> server_id
        val serverIds = mutableSetOf<String>()
        for (roleGroupId in roleGroupIds) {
            val roleResponse: DatabaseResponse = databaseClient.get("discord_server_role_groups") {
                header("Authorization", "Bearer $accessToken")
                header("apikey", supabaseKey)
                parameter("select", "server_id")
                parameter("external_group_id", "eq.$roleGroupId")
                parameter("limit", "1")
            }
            json.decodeFromString<List<Map<String, String>>>(roleResponse.bodyAsText())
                .firstOrNull()?.get("server_id")?.let { serverIds.add(it) }
        }
        return serverIds.toList()
    }

    suspend fun hasPendingReconcileJobsForExternalGroup(externalGroupId: String): Boolean {
        // FAILED jobs that have a future next_retry_at are still "live" — they will be
        // retried by the worker. Include them so maybeArchiveDeletingGroups doesn't fire
        // while a sync is scheduled to retry.
        val response: DatabaseResponse = databaseClient.get("sync_jobs") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "id")
            parameter("external_group_id", "eq.$externalGroupId")
            parameter("action", "eq.RECONCILE_ASSET")
            parameter("status", "in.(PENDING,RUNNING,FAILED)")
            parameter("limit", "1")
        }
        return json.decodeFromString<List<Map<String, String>>>(response.bodyAsText()).isNotEmpty()
    }

    suspend fun createSyncJob(
        externalGroupId: String,
        groupType: String,
        tenantName: String,
        action: String
    ): com.example.services.SyncJobEntity {
        val response = try {
            databaseClient.post("sync_jobs") {
                header("Authorization", "Bearer $accessToken")
                header("apikey", supabaseKey)
                header("Prefer", "return=representation")
                contentType(ContentType.Application.Json)
                setBody("""{"external_group_id":"$externalGroupId","group_type":"$groupType","tenant_name":"$tenantName","action":"$action"}""")
            }
        } catch (error: UpstreamGraphqlException) {
            if (error.errors.none { it.message.contains("idx_sync_jobs_one_active_reconcile") }) throw error
            null
        }
        if (response != null) {
            return json.decodeFromString<List<com.example.services.SyncJobEntity>>(response.bodyAsText()).first()
        }
        // The partial unique index found an active reconciliation; return that job.
        val existing: DatabaseResponse = databaseClient.get("sync_jobs") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "*")
            parameter("external_group_id", "eq.$externalGroupId")
            parameter("action", "eq.$action")
            parameter("status", "in.(PENDING,RUNNING)")
            parameter("order", "created_at.desc")
            parameter("limit", "1")
        }
        return json.decodeFromString<List<com.example.services.SyncJobEntity>>(existing.bodyAsText())
            .firstOrNull()
            ?: error("createSyncJob: conflict but no active RECONCILE_ASSET job found for externalGroupId=$externalGroupId")
    }

    suspend fun updateSyncJob(
        id: String,
        status: String,
        lastError: String? = null,
        planSummary: String? = null,
        attemptCount: Int? = null,
        nextRetryAt: String? = null,
    ): com.example.services.SyncJobEntity {
        val completedAt = if (status in listOf("SUCCEEDED", "FAILED", "EXHAUSTED", "ABANDONED")) "\"${java.time.Instant.now()}\"" else "null"
        val errorJson = if (lastError != null) "\"${lastError.replace("\"", "\\\"")}\"" else "null"
        val summaryJson = if (planSummary != null) "\"${planSummary.replace("\"", "\\\"")}\"" else "null"
        val nextRetryJson = if (nextRetryAt != null) "\"$nextRetryAt\"" else "null"
        val attemptFragment = if (attemptCount != null) ""","attempt_count":$attemptCount""" else ""
        val body = """{"status":"$status","last_error":$errorJson,"plan_summary":$summaryJson,"completed_at":$completedAt,"next_retry_at":$nextRetryJson$attemptFragment}"""
        val idColumn = idColumn("sync_jobs")
        val response: DatabaseResponse = databaseClient.patch("sync_jobs") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            parameter("_uuid_id", "eq.$id")
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        return json.decodeFromString<List<com.example.services.SyncJobEntity>>(response.bodyAsText()).first()
    }

    // -------------------------------------------------------------------------
    // ViaAccess: External identities
    // -------------------------------------------------------------------------

    suspend fun getExternalIdentitiesForPerson(personId: String): List<com.example.services.ExternalIdentityEntity> {
        val response: DatabaseResponse = databaseClient.get("external_identities") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "*")
            parameter("person_id", "eq.$personId")
        }
        return json.decodeFromString(response.bodyAsText())
    }

    suspend fun getExternalIdentitiesByProvider(provider: String): List<com.example.services.ExternalIdentityEntity> {
        val response: DatabaseResponse = databaseClient.get("external_identities") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "*")
            parameter("provider", "eq.$provider")
        }
        return json.decodeFromString(response.bodyAsText())
    }

    suspend fun getExternalIdentitiesForPersonsAndProvider(
        personIds: List<String>,
        provider: String
    ): List<com.example.services.ExternalIdentityEntity> {
        if (personIds.isEmpty()) return emptyList()
        val inClause = personIds.joinToString(",") { "\"$it\"" }
        val response: DatabaseResponse = databaseClient.get("external_identities") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "*")
            parameter("provider", "eq.$provider")
            parameter("person_id", "in.($inClause)")
        }
        return json.decodeFromString(response.bodyAsText())
    }

    suspend fun upsertExternalIdentity(
        personId: String,
        provider: String,
        externalUserId: String,
        externalUsername: String,
        verified: Boolean = false
    ): com.example.services.ExternalIdentityEntity {
        val verifiedAt = if (verified) "\"${java.time.Instant.now()}\"" else "null"
        val body = """{"person_id":"$personId","provider":"$provider","external_user_id":"$externalUserId","external_username":"$externalUsername","verified_at":$verifiedAt}"""
        val response: DatabaseResponse = databaseClient.post("external_identities") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation,resolution=merge-duplicates")
            contentType(ContentType.Application.Json)
            parameter("on_conflict", "person_id,provider")
            setBody(body)
        }
        return json.decodeFromString<List<com.example.services.ExternalIdentityEntity>>(response.bodyAsText()).first()
    }

    // -------------------------------------------------------------------------
    // ViaAccess: Cross-tenant membership summary (for Group.accessSummary)
    // -------------------------------------------------------------------------

    suspend fun getPolicySummaryForGroups(groupIds: List<String>): Map<String, List<com.example.services.PolicySummaryRow>> {
        if (groupIds.isEmpty()) return emptyMap()
        val result = groupIds.associateWithTo(mutableMapOf()) { mutableListOf<com.example.services.PolicySummaryRow>() }

        @Serializable
        data class MembershipWithGroup(
            val id: String,
            val group_id: String,
            val external_group_id: String,
            val permission: String,
            val sync_status: String,
            val external_groups: com.example.services.ExternalGroupEntity? = null,
        )

        val idList = groupIds.joinToString(",")

        val teamResponse: DatabaseResponse = databaseClient.get("github_team_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "id,group_id,external_group_id,permission,sync_status,external_groups(*)")
            parameter("group_id", "in.($idList)")
        }
        for (p in json.decodeFromString<List<MembershipWithGroup>>(teamResponse.bodyAsText())) {
            val eg = p.external_groups ?: continue
            result[p.group_id]?.add(com.example.services.PolicySummaryRow(
                id = p.id, external_group_id = p.external_group_id, group_type = "GITHUB_TEAM", group_name = eg.name,
                external_id = eg.external_id, permission = p.permission, sync_status = p.sync_status
            ))
        }

        val asanaResponse: DatabaseResponse = databaseClient.get("asana_project_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "id,group_id,external_group_id,permission,sync_status,external_groups(*)")
            parameter("group_id", "in.($idList)")
        }
        for (p in json.decodeFromString<List<MembershipWithGroup>>(asanaResponse.bodyAsText())) {
            val eg = p.external_groups ?: continue
            result[p.group_id]?.add(com.example.services.PolicySummaryRow(
                id = p.id, external_group_id = p.external_group_id, group_type = "ASANA_PROJECT", group_name = eg.name,
                external_id = eg.external_id, permission = p.permission, sync_status = p.sync_status
            ))
        }

        val discordResponse: DatabaseResponse = databaseClient.get("discord_org_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "id,group_id,external_group_id,permission,sync_status,external_groups(*)")
            parameter("group_id", "in.($idList)")
        }
        for (p in json.decodeFromString<List<MembershipWithGroup>>(discordResponse.bodyAsText())) {
            val eg = p.external_groups ?: continue
            result[p.group_id]?.add(com.example.services.PolicySummaryRow(
                id = p.id, external_group_id = p.external_group_id, group_type = "DISCORD_ORG", group_name = eg.name,
                external_id = eg.external_id, permission = p.permission, sync_status = p.sync_status
            ))
        }

        val googleResponse: DatabaseResponse = databaseClient.get("google_org_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "id,group_id,external_group_id,permission,sync_status,external_groups(*)")
            parameter("group_id", "in.($idList)")
        }
        for (p in json.decodeFromString<List<MembershipWithGroup>>(googleResponse.bodyAsText())) {
            val eg = p.external_groups ?: continue
            result[p.group_id]?.add(com.example.services.PolicySummaryRow(
                id = p.id, external_group_id = p.external_group_id, group_type = "GOOGLE_ORG", group_name = eg.name,
                external_id = eg.external_id, permission = p.permission, sync_status = p.sync_status
            ))
        }

        val discordRoleResponse: DatabaseResponse = databaseClient.get("discord_server_role_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "id,group_id,external_group_id,permission,sync_status,external_groups(*)")
            parameter("group_id", "in.($idList)")
        }
        for (p in json.decodeFromString<List<MembershipWithGroup>>(discordRoleResponse.bodyAsText())) {
            val eg = p.external_groups ?: continue
            result[p.group_id]?.add(com.example.services.PolicySummaryRow(
                id = p.id, external_group_id = p.external_group_id, group_type = "DISCORD_SERVER_ROLE", group_name = eg.name,
                external_id = eg.external_id, permission = p.permission, sync_status = p.sync_status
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
            val egIdList = unhealthyEgIds.joinToString(",") { "\"$it\"" }
            val syncJobResponse: DatabaseResponse = databaseClient.get("sync_jobs") {
                header("Authorization", "Bearer $accessToken")
                header("apikey", supabaseKey)
                parameter("select", "external_group_id,last_error")
                parameter("external_group_id", "in.($egIdList)")
                parameter("status", "in.(BLOCKED,FAILED,EXHAUSTED)")
                parameter("order", "created_at.desc")
            }
            val lastErrors = json.decodeFromString<List<SyncJobError>>(syncJobResponse.bodyAsText())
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

    suspend fun getPolicySummaryForGroup(groupId: String): List<com.example.services.PolicySummaryRow> {
        val rows = mutableListOf<com.example.services.PolicySummaryRow>()

        @Serializable
        data class MembershipWithGroup(
            val id: String,
            val external_group_id: String,
            val permission: String,
            val sync_status: String,
            val external_groups: com.example.services.ExternalGroupEntity? = null,
        )

        // GitHub team memberships — join external_groups in one query
        val teamResponse: DatabaseResponse = databaseClient.get("github_team_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "id,external_group_id,permission,sync_status,external_groups(*)")
            parameter("group_id", "eq.$groupId")
        }
        for (p in json.decodeFromString<List<MembershipWithGroup>>(teamResponse.bodyAsText())) {
            val eg = p.external_groups ?: continue
            rows.add(com.example.services.PolicySummaryRow(
                id = p.id, external_group_id = p.external_group_id, group_type = "GITHUB_TEAM", group_name = eg.name,
                external_id = eg.external_id, permission = p.permission, sync_status = p.sync_status
            ))
        }

        // Asana project memberships — join external_groups in one query
        val asanaResponse: DatabaseResponse = databaseClient.get("asana_project_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "id,external_group_id,permission,sync_status,external_groups(*)")
            parameter("group_id", "eq.$groupId")
        }
        for (p in json.decodeFromString<List<MembershipWithGroup>>(asanaResponse.bodyAsText())) {
            val eg = p.external_groups ?: continue
            rows.add(com.example.services.PolicySummaryRow(
                id = p.id, external_group_id = p.external_group_id, group_type = "ASANA_PROJECT", group_name = eg.name,
                external_id = eg.external_id, permission = p.permission, sync_status = p.sync_status
            ))
        }

        // Discord org memberships
        val discordResponse: DatabaseResponse = databaseClient.get("discord_org_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "id,external_group_id,permission,sync_status,external_groups(*)")
            parameter("group_id", "eq.$groupId")
        }
        for (p in json.decodeFromString<List<MembershipWithGroup>>(discordResponse.bodyAsText())) {
            val eg = p.external_groups ?: continue
            rows.add(com.example.services.PolicySummaryRow(
                id = p.id, external_group_id = p.external_group_id, group_type = "DISCORD_ORG", group_name = eg.name,
                external_id = eg.external_id, permission = p.permission, sync_status = p.sync_status
            ))
        }

        // Google org memberships
        val googleResponse: DatabaseResponse = databaseClient.get("google_org_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "id,external_group_id,permission,sync_status,external_groups(*)")
            parameter("group_id", "eq.$groupId")
        }
        for (p in json.decodeFromString<List<MembershipWithGroup>>(googleResponse.bodyAsText())) {
            val eg = p.external_groups ?: continue
            rows.add(com.example.services.PolicySummaryRow(
                id = p.id, external_group_id = p.external_group_id, group_type = "GOOGLE_ORG", group_name = eg.name,
                external_id = eg.external_id, permission = p.permission, sync_status = p.sync_status
            ))
        }

        return rows
    }

    // -------------------------------------------------------------------------
    // Admin: provider user roster + invite-and-link
    // -------------------------------------------------------------------------

    suspend fun getExternalIdentitiesByProviderWithPersons(provider: String): List<com.example.services.ExternalIdentityEntity> {
        val response: DatabaseResponse = databaseClient.get("external_identities") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "*")
            parameter("provider", "eq.$provider")
        }
        return json.decodeFromString(response.bodyAsText())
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
        val value =
            databaseClient.execute(
                document =
                    "query CheckTenantPermission(\$userId: UUID!, \$tenant: String!, \$permission: String!) { " +
                        "checkTenantPermissionForUser(pUserId: \$userId, pTenant: \$tenant, " +
                        "pRequiredPermission: \$permission) }",
                variables = buildJsonObject {
                    put("userId", userId)
                    put("tenant", tenantName)
                    put("permission", required.name)
                },
                responseKey = "checkTenantPermissionForUser",
            )
        return json.decodeFromJsonElement(value)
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
        val teamResponse: DatabaseResponse = databaseClient.get("github_team_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "external_group_id")
            parameter("group_id", "eq.$groupId")
        }
        for (p in json.decodeFromString<List<MembershipRow>>(teamResponse.bodyAsText())) {
            val eg = getExternalGroupById(p.external_group_id) ?: continue
            affected.add(com.example.services.AffectedAsset(assetId = eg.id, assetType = eg.group_type, tenantName = eg.tenant_name))
        }

        // Asana project memberships
        val asanaProjectResponse: DatabaseResponse = databaseClient.get("asana_project_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "external_group_id")
            parameter("group_id", "eq.$groupId")
        }
        for (p in json.decodeFromString<List<MembershipRow>>(asanaProjectResponse.bodyAsText())) {
            val eg = getExternalGroupById(p.external_group_id) ?: continue
            affected.add(com.example.services.AffectedAsset(assetId = eg.id, assetType = eg.group_type, tenantName = eg.tenant_name))
        }

        // Discord org memberships
        val discordResponse: DatabaseResponse = databaseClient.get("discord_org_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "external_group_id")
            parameter("group_id", "eq.$groupId")
        }
        for (p in json.decodeFromString<List<MembershipRow>>(discordResponse.bodyAsText())) {
            val eg = getExternalGroupById(p.external_group_id) ?: continue
            affected.add(com.example.services.AffectedAsset(assetId = eg.id, assetType = eg.group_type, tenantName = eg.tenant_name))
        }

        // Google org memberships
        val googleResponse: DatabaseResponse = databaseClient.get("google_org_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "external_group_id")
            parameter("group_id", "eq.$groupId")
        }
        for (p in json.decodeFromString<List<MembershipRow>>(googleResponse.bodyAsText())) {
            val eg = getExternalGroupById(p.external_group_id) ?: continue
            affected.add(com.example.services.AffectedAsset(assetId = eg.id, assetType = eg.group_type, tenantName = eg.tenant_name))
        }

        return affected
    }

    // -------------------------------------------------------------------------
    // ViaAccess: Single-membership lookups (used before deletion for reconcile)
    // -------------------------------------------------------------------------

    suspend fun getGitHubTeamMembershipById(id: String): com.example.services.GitHubTeamMembershipEntity? {
        val response: DatabaseResponse = databaseClient.get("github_team_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "*")
            parameter("id", "eq.$id")
        }
        return json.decodeFromString<List<com.example.services.GitHubTeamMembershipEntity>>(response.bodyAsText()).firstOrNull()
    }

    suspend fun getGitHubOrgMembershipsByGroup(externalGroupId: String): List<com.example.services.GitHubOrgMembershipEntity> {
        val response: DatabaseResponse = databaseClient.get("github_org_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "*")
            parameter("external_group_id", "eq.$externalGroupId")
        }
        return json.decodeFromString(response.bodyAsText())
    }

    suspend fun createGitHubOrgMembership(externalGroupId: String, groupId: String, permission: String): com.example.services.GitHubOrgMembershipEntity {
        val policyResponse: DatabaseResponse = databaseClient.post("external_group_accesses") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody("""{"policy_type":"GITHUB_ORG","group_id":"$groupId","external_group_id":"$externalGroupId","permission":"$permission","sync_status":"PENDING"}""")
        }
        val policyId = json.decodeFromString<List<com.example.services.ExternalGroupAccessEntity>>(policyResponse.bodyAsText()).first().id

        val response: DatabaseResponse = databaseClient.post("github_org_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody("""{"id":"$policyId","external_group_id":"$externalGroupId","group_id":"$groupId","permission":"$permission"}""")
        }
        return json.decodeFromString<List<com.example.services.GitHubOrgMembershipEntity>>(response.bodyAsText()).first()
    }

    suspend fun deleteGitHubOrgMembership(id: String): Boolean {
        databaseClient.delete("external_group_accesses") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("_uuid_id", "eq.$id")
        }
        return true
    }

    suspend fun getGitHubOrgMembershipById(id: String): com.example.services.GitHubOrgMembershipEntity? {
        val response: DatabaseResponse = databaseClient.get("github_org_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "*")
            parameter("id", "eq.$id")
        }
        return json.decodeFromString<List<com.example.services.GitHubOrgMembershipEntity>>(response.bodyAsText()).firstOrNull()
    }

    suspend fun getAsanaProjectMembershipById(id: String): com.example.services.AsanaProjectMembershipEntity? {
        val response: DatabaseResponse = databaseClient.get("asana_project_memberships") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "*")
            parameter("id", "eq.$id")
        }
        return json.decodeFromString<List<com.example.services.AsanaProjectMembershipEntity>>(response.bodyAsText()).firstOrNull()
    }

    /**
     * Update sync_status on all membership rows for a given external group.
     * Called by the sync executor after a job SUCCEEDS or FAILS.
     */
    suspend fun updateMembershipSyncStatus(externalGroupId: String, syncStatus: String) {
        val body = """{"sync_status":"$syncStatus"}"""
        for (table in listOf("github_team_memberships", "asana_project_memberships")) {
            databaseClient.patch("$table") {
                header("Authorization", "Bearer $accessToken")
                header("apikey", supabaseKey)
                parameter("external_group_id", "eq.$externalGroupId")
                contentType(ContentType.Application.Json)
                setBody(body)
            }
        }
        updateExternalGroupAccessesForExternalGroup(externalGroupId, body)
    }

    // -------------------------------------------------------------------------
    // ViaAccess Phase 4: Access requests
    // -------------------------------------------------------------------------

    suspend fun getRequestableExternalGroups(tenantName: String?, query: String?): List<com.example.services.ExternalGroupEntity> {
        val response: DatabaseResponse = databaseClient.get("external_groups") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "*")
            parameter("requestable", "eq.true")
            if (tenantName != null) parameter("tenant_name", "eq.$tenantName")
            if (!query.isNullOrBlank()) parameter("name", "ilike.*$query*")
        }
        return json.decodeFromString(response.bodyAsText())
    }

    suspend fun createAccessRequest(
        tenantName: String,
        externalGroupId: String,
        groupId: String,
        requestedPermission: String,
        requestedBy: String,
    ): com.example.services.AccessRequestEntity {
        val body = """{"tenant_name":"$tenantName","external_group_id":"$externalGroupId","group_id":"$groupId","requested_permission":"$requestedPermission","requested_by":"$requestedBy"}"""
        val response: DatabaseResponse = databaseClient.post("access_requests") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        return json.decodeFromString<List<com.example.services.AccessRequestEntity>>(response.bodyAsText()).first()
    }

    suspend fun getAccessRequestById(id: String): com.example.services.AccessRequestEntity? {
        val response: DatabaseResponse = databaseClient.get("access_requests") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "*")
            parameter("_uuid_id", "eq.$id")
        }
        return json.decodeFromString<List<com.example.services.AccessRequestEntity>>(response.bodyAsText()).firstOrNull()
    }

    suspend fun getPendingAccessRequests(tenantName: String): List<com.example.services.AccessRequestEntity> {
        val response: DatabaseResponse = databaseClient.get("access_requests") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("select", "*")
            parameter("tenant_name", "eq.$tenantName")
            parameter("status", "eq.PENDING")
            parameter("order", "requested_at.asc")
        }
        return json.decodeFromString(response.bodyAsText())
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
        val body = """{"status":"$status","reviewed_by":$reviewedByJson,"reviewer_note":$noteJson,"reviewed_at":"${java.time.Instant.now()}"}"""
        val response: DatabaseResponse = databaseClient.patch("access_requests") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            parameter("_uuid_id", "eq.$id")
            parameter("status", "eq.PENDING")  // Only update if still PENDING — concurrent reviewer gets empty response
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        return json.decodeFromString<List<com.example.services.AccessRequestEntity>>(response.bodyAsText()).firstOrNull()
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
        val response: DatabaseResponse = databaseClient.post("import_requests") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        return json.decodeFromString<List<com.example.services.ImportRequestEntity>>(response.bodyAsText()).first()
    }

    suspend fun getPendingImportRequests(tenantName: String): List<com.example.services.ImportRequestEntity> {
        val response: DatabaseResponse = databaseClient.get("import_requests") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("tenant_name", "eq.$tenantName")
            parameter("status", "eq.PENDING")
            parameter("order", "requested_at.desc")
        }
        return json.decodeFromString(response.bodyAsText())
    }

    suspend fun getImportRequestById(id: String): com.example.services.ImportRequestEntity? {
        val response: DatabaseResponse = databaseClient.get("import_requests") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("_uuid_id", "eq.$id")
            parameter("select", "*")
        }
        return json.decodeFromString<List<com.example.services.ImportRequestEntity>>(
            response.bodyAsText()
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
        val body = """{"status":"$status","reviewed_by":$reviewedByJson,"reviewer_note":$noteJson,"reviewed_at":"${java.time.Instant.now()}","result_group_id":$groupIdJson,"result_imported":$importedJson,"result_already_member":$alreadyMemberJson}"""
        val response: DatabaseResponse = databaseClient.patch("import_requests") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            parameter("_uuid_id", "eq.$id")
            parameter("status", "eq.PENDING")
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        return json.decodeFromString<List<com.example.services.ImportRequestEntity>>(response.bodyAsText()).firstOrNull()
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
        val response: DatabaseResponse = databaseClient.post("onboarding_requests") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody("""{"person_id":"$personId"}""")
        }
        return json.decodeFromString<List<com.example.services.OnboardingRequestEntity>>(response.bodyAsText()).first()
    }

    suspend fun updateOnboardingRequest(id: String, body: String): com.example.services.OnboardingRequestEntity {
        val response: DatabaseResponse = databaseClient.patch("onboarding_requests") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            parameter("_uuid_id", "eq.$id")
            setBody(body)
        }
        return json.decodeFromString<List<com.example.services.OnboardingRequestEntity>>(response.bodyAsText()).first()
    }

    suspend fun getOnboardingRequestsByStatus(status: String): List<com.example.services.OnboardingRequestEntity> {
        val response: DatabaseResponse = databaseClient.get("onboarding_requests") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("status", "eq.$status")
            parameter("select", "*")
        }
        return json.decodeFromString(response.bodyAsText())
    }

    suspend fun getOnboardingRequestByPerson(personId: String): com.example.services.OnboardingRequestEntity? {
        val response: DatabaseResponse = databaseClient.get("onboarding_requests") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("person_id", "eq.$personId")
            parameter("select", "*")
            parameter("limit", "1")
        }
        return json.decodeFromString<List<com.example.services.OnboardingRequestEntity>>(response.bodyAsText()).firstOrNull()
    }

    suspend fun getOnboardingRequestById(id: String): com.example.services.OnboardingRequestEntity? {
        val response: DatabaseResponse = databaseClient.get("onboarding_requests") {
            header("Authorization", "Bearer $accessToken")
            header("apikey", supabaseKey)
            parameter("_uuid_id", "eq.$id")
            parameter("select", "*")
        }
        return json.decodeFromString<List<com.example.services.OnboardingRequestEntity>>(response.bodyAsText()).firstOrNull()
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
        check(response.status.isSuccess()) { "Creating auth user failed (${response.status.value}): $body" }
        val responseJson = json.decodeFromString<kotlinx.serialization.json.JsonObject>(body)
        val authIdElement = responseJson["id"]
            ?: (responseJson["user"] as? kotlinx.serialization.json.JsonObject)?.get("id")
        val authId = authIdElement
            ?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
            ?: error("Creating auth user returned no user id")

        // The create_person_for_new_user trigger fires and creates a blank person for this auth user.
        // Delete that blank so the unique constraint on auth_user_id doesn't block linking the real person.
        val idColumn = idColumn("persons")
        databaseClient.delete("persons") {
            header("Authorization", "Bearer $serviceRoleJwt")
            header("apikey", serviceRoleKey)
            parameter("auth_user_id", "eq.$authId")
            parameter("_uuid_id", "neq.$personId")  // don't delete the real person if trigger somehow linked it
        }

        // Link the real person to this auth user
        databaseClient.patch("persons") {
            header("Authorization", "Bearer $serviceRoleJwt")
            header("apikey", serviceRoleKey)
            contentType(ContentType.Application.Json)
            parameter("_uuid_id", "eq.$personId")
            setBody("""{"auth_user_id":"$authId"}""")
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
                setBody("""{"email":"$email","create_user":true,"options":{"redirect_to":"$redirectTo"}}""")
            }
        }
    }
}
