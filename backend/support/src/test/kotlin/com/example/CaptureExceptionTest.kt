package com.example

import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.util.concurrent.CancellationException

class CaptureExceptionTest {
    @Test
    fun `fatal errors escape fallback handling`() {
        val failure = AssertionError("fatal")
        val actual = assertThrows(AssertionError::class.java) {
            captureException { throw failure }.getOrDefault("fallback")
        }
        assertSame(failure, actual)
    }

    @Test
    fun `cancellation escapes fallback handling`() {
        val failure = CancellationException("cancelled")
        val actual = assertThrows(CancellationException::class.java) {
            captureException { throw failure }.getOrDefault("fallback")
        }
        assertSame(failure, actual)
    }

    @Test
    fun `recoverable failures retain their original identity`() {
        val failure = IllegalArgumentException("invalid")
        assertSame(failure, captureException { throw failure }.exceptionOrNull())
    }
}
