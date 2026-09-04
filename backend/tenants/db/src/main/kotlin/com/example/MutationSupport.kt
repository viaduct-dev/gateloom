package com.example

import viaduct.api.grts.UserError
import viaduct.api.grts.UserErrorCode
import viaduct.api.context.ExecutionContext

// Duplicated (not shared) in tenants:auth's own MutationSupport.kt — this touches GRT types,
// which aren't reachable from a plain shared library, and modules can't depend on each other
// directly. Keep both copies in sync if the error-code heuristic changes.

/**
 * Maps a caught exception to a [UserError] GRT, inferring the appropriate [UserErrorCode]
 * from the message text. Used by mutation resolvers to convert in-resolver failures
 * (IllegalArgumentException from require() / requireTenantPermission()) into payload errors
 * rather than top-level GraphQL errors.
 */
fun ExecutionContext.buildUserError(e: Throwable): UserError {
    val msg = e.message ?: "An unexpected error occurred"
    val code = when {
        msg.contains("Admin required", ignoreCase = true) ||
        msg.contains("permission", ignoreCase = true) ||
        msg.contains("not authorized", ignoreCase = true) ||
        msg.contains("Insufficient permission", ignoreCase = true) -> UserErrorCode.PERMISSION_DENIED
        msg.contains("not found", ignoreCase = true) -> UserErrorCode.NOT_FOUND
        msg.contains("already exists", ignoreCase = true) ||
        msg.contains("duplicate", ignoreCase = true) -> UserErrorCode.ALREADY_EXISTS
        msg.contains("invalid", ignoreCase = true) ||
        msg.contains("must be", ignoreCase = true) ||
        msg.contains("cannot", ignoreCase = true) -> UserErrorCode.VALIDATION_ERROR
        else -> UserErrorCode.INTERNAL_ERROR
    }
    return UserError.Builder(this).message(msg).code(code).field(null).build()
}
