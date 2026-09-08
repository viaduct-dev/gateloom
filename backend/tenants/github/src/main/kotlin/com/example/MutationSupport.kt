package com.example

import viaduct.api.grts.UserError
import viaduct.api.grts.UserErrorCode
import viaduct.api.context.ExecutionContext

// Duplicated from tenants:db's MutationSupport.kt when tenants:github was stood up: this is the
// thin GRT-construction shim, which touches GRT types unreachable from a plain shared library,
// so modules can't depend on each other directly. The actual classification heuristic lives in
// libs:db-shared's classifyUserError — only this mechanical enum-to-GRT mapping is duplicated.

/**
 * Maps a caught exception to a [UserError] GRT via [classifyUserError]. Used by mutation
 * resolvers to convert in-resolver failures (IllegalArgumentException from require() /
 * requireTenantPermission()) into payload errors rather than top-level GraphQL errors.
 */
fun ExecutionContext.buildUserError(e: Throwable): UserError {
    val (msg, classification) = classifyUserError(e)
    val code = when (classification) {
        UserErrorClassification.PERMISSION_DENIED -> UserErrorCode.PERMISSION_DENIED
        UserErrorClassification.NOT_FOUND -> UserErrorCode.NOT_FOUND
        UserErrorClassification.ALREADY_EXISTS -> UserErrorCode.ALREADY_EXISTS
        UserErrorClassification.VALIDATION_ERROR -> UserErrorCode.VALIDATION_ERROR
        UserErrorClassification.INTERNAL_ERROR -> UserErrorCode.INTERNAL_ERROR
    }
    return UserError.Builder(this).message(msg).code(code).field(null).build()
}
