package com.example

/**
 * Domain-level classification of a caught exception, independent of any GraphQL/GRT
 * representation. The heuristic here — inferring a category from the exception message —
 * has nothing to do with Viaduct, so it lives in a plain library every module can share.
 * Each module's own `buildUserError` (duplicated, not shared — see MutationSupport.kt for why)
 * maps this to the generated `UserErrorCode` GRT.
 */
enum class UserErrorClassification {
    PERMISSION_DENIED,
    NOT_FOUND,
    ALREADY_EXISTS,
    VALIDATION_ERROR,
    INTERNAL_ERROR,
}

/**
 * Infers a [UserErrorClassification] from a caught exception's message text.
 * Returns the (possibly-defaulted) message alongside the classification.
 */
fun classifyUserError(e: Throwable): Pair<String, UserErrorClassification> {
    val msg = e.message ?: "An unexpected error occurred"
    val classification = when {
        msg.contains("Admin required", ignoreCase = true) ||
        msg.contains("permission", ignoreCase = true) ||
        msg.contains("not authorized", ignoreCase = true) ||
        msg.contains("Insufficient permission", ignoreCase = true) -> UserErrorClassification.PERMISSION_DENIED
        msg.contains("not found", ignoreCase = true) -> UserErrorClassification.NOT_FOUND
        msg.contains("already exists", ignoreCase = true) ||
        msg.contains("duplicate", ignoreCase = true) -> UserErrorClassification.ALREADY_EXISTS
        msg.contains("invalid", ignoreCase = true) ||
        msg.contains("must be", ignoreCase = true) ||
        msg.contains("cannot", ignoreCase = true) -> UserErrorClassification.VALIDATION_ERROR
        else -> UserErrorClassification.INTERNAL_ERROR
    }
    return msg to classification
}
