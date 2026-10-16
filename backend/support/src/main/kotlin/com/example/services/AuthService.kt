package com.example.services

import com.example.AuthenticatedSupabaseClient
import com.example.AuthSessionResponse
import com.example.GraphQLRequestContext
import com.example.SupabaseService
import io.github.jan.supabase.auth.user.UserInfo
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Service for handling authentication and authorization
 */
class AuthService(
    private val supabaseService: SupabaseService
) {
    /**
     * Verify a JWT access token with Supabase Auth
     * Returns the user info if valid, throws exception if invalid
     */
    suspend fun verifyToken(accessToken: String): UserInfo {
        return supabaseService.verifyToken(accessToken)
    }

    /**
     * Create a GraphQL request context from a verified access token.
     *
     * JWT payloads are attacker-controlled until their signature has been
     * validated. Use the user returned by Supabase Auth as the source of truth
     * for identity and authorization claims.
     */
    suspend fun createRequestContext(accessToken: String): GraphQLRequestContext {
        val user = verifyToken(accessToken)
        val isAdmin = user.appMetadata?.get("is_admin")?.jsonPrimitive?.booleanOrNull ?: false

        return GraphQLRequestContext(
            userId = user.id,
            accessToken = accessToken,
            isAdmin = isAdmin
        )
    }

    /**
     * Get an authenticated Supabase client for the given request context
     */
    fun getAuthenticatedClient(requestContext: Any?): AuthenticatedSupabaseClient {
        return supabaseService.getAuthenticatedClient(requestContext)
    }

    /**
     * Select the Viaduct schema ID. isAdmin gets the admin schema; everyone else gets
     * the default schema (which includes all tenant scopes). Access to individual
     * tenant types is enforced per-type by the checker executors, not by schema selection.
     */
    fun getSchemaId(requestContext: GraphQLRequestContext): String =
        if (requestContext.isAdmin) "admin" else "default"

    /**
     * Sign in with email and password.
     * Returns auth session with tokens.
     */
    suspend fun signIn(email: String, password: String): AuthSessionResponse {
        return supabaseService.signIn(email, password)
    }

    /**
     * Sign up with email and password.
     * Returns auth session with tokens.
     */
    suspend fun signUp(email: String, password: String): AuthSessionResponse {
        return supabaseService.signUp(email, password)
    }

    /**
     * Refresh an access token using a refresh token.
     * Returns new auth session with tokens.
     */
    suspend fun refreshToken(refreshToken: String): AuthSessionResponse {
        return supabaseService.refreshToken(refreshToken)
    }

    /**
     * Get the Supabase URL (for public config endpoint)
     */
    fun getSupabaseUrl(): String = supabaseService.publicSupabaseUrl

    /**
     * Get the Supabase anon key (for public config endpoint)
     */
    fun getSupabaseAnonKey(): String = supabaseService.supabaseKey
}
