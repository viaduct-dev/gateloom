package com.example.config

import com.example.AuthenticatedSupabaseClient
import com.example.GraphQLRequestContext
import com.example.services.PersonEntity

/**
 * Request-scoped context containing authentication and client information.
 *
 * This data class provides type-safe access to request-specific data.
 * Each GraphQL request gets its own RequestContext instance created
 * directly by the authentication plugin.
 */
data class RequestContext(
    /**
     * The GraphQL request context containing user authentication info.
     */
    val graphQLContext: GraphQLRequestContext,

    /**
     * The authenticated Supabase client configured for the current user.
     */
    val authenticatedClient: AuthenticatedSupabaseClient,

    /**
     * Cached Person record for the current user. Populated lazily on first
     * access via ctx.currentPerson() and reused for the lifetime of the request.
     */
    var cachedCurrentPerson: PersonEntity? = null,

    /** Cached database-visible groups shared by all type-level Group checks. */
    var cachedVisibleGroupIds: Set<String>? = null,
)
