package com.example

import java.util.concurrent.CancellationException

/** Captures recoverable exceptions without consuming cancellation or JVM errors. */
inline fun <T> captureException(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (failure: CancellationException) {
        throw failure
    } catch (failure: Exception) {
        Result.failure(failure)
    }
