package com.example.resolvers

import com.example.AuthenticatedSupabaseClient
import com.example.GraphQLRequestContext
import com.example.config.RequestContext
import com.example.services.PersonEntity
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import viaduct.api.context.ExecutionContext

/**
 * Internal extension to get RequestContext from Viaduct's ExecutionContext.
 * Resolvers should use the specific extension properties/functions instead.
 */
@PublishedApi
internal val ExecutionContext.requestContextInternal: RequestContext
    get() = requestContext as RequestContext

/**
 * Extension property to access the authenticated Supabase client directly.
 * Usage in resolvers: ctx.authenticatedClient
 */
val ExecutionContext.authenticatedClient: AuthenticatedSupabaseClient
    get() = requestContextInternal.authenticatedClient

/**
 * Extension property to access the GraphQL request context (user ID, admin status, etc.)
 * Usage in resolvers: ctx.graphQLContext
 */
val ExecutionContext.graphQLContext: GraphQLRequestContext
    get() = requestContextInternal.graphQLContext

/**
 * Extension property to get the current user's Supabase auth UUID.
 * Usage in resolvers: ctx.userId
 */
val ExecutionContext.userId: String
    get() = requestContextInternal.graphQLContext.userId

/**
 * Extension property to check if the current user is an admin.
 * Usage in resolvers: if (ctx.isAdmin) { ... }
 */
val ExecutionContext.isAdmin: Boolean
    get() = requestContextInternal.graphQLContext.isAdmin

/**
 * Fetches the Person record for the currently authenticated user.
 * Returns null if the user has no linked person (e.g. freshly created auth account).
 * Result is cached on the RequestContext for the lifetime of the request.
 * Usage in resolvers: val person = ctx.currentPerson()
 */
suspend fun ExecutionContext.currentPerson(): PersonEntity? {
    val rc = requestContextInternal
    rc.cachedCurrentPerson?.let { return it }
    val person = authenticatedClient.getPersonsByAuthUserId(listOf(userId)).firstOrNull()
    rc.cachedCurrentPerson = person
    return person
}

/**
 * Like currentPerson() but throws if no person is found.
 */
suspend fun ExecutionContext.requireCurrentPerson(): PersonEntity =
    currentPerson() ?: error("No person record found for current user")

/**
 * Convenience extension to enforce a tenant permission check within a resolver.
 * Throws IllegalArgumentException if the current user does not have the required permission.
 */
/**
 * Decodes a Viaduct global ID string (base64 "TypeName:uuid") to its internal UUID.
 * Use this for mutation arguments typed as ID! without @idOf, where Viaduct passes the
 * raw base64 string rather than a GlobalID object.
 */
fun decodeGlobalId(globalId: String): String =
    String(java.util.Base64.getDecoder().decode(globalId)).substringAfter(':')

suspend fun ExecutionContext.requireTenantPermission(
    authService: ViaAccessAuthorizationService,
    tenantName: String,
    required: TenantPermission,
) = authService.requireTenantPermission(authenticatedClient, userId, tenantName, required)
