package app.akaread.crash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class GlobalExceptionHandlerTest {
    @Test
    fun uncaughtExceptionAlwaysDelegatesToDefaultHandlerWhenLoggingOrLaunchFails() {
        var delegatedThread: Thread? = null
        var delegatedError: Throwable? = null
        val handler =
            GlobalExceptionHandler(
                defaultHandler = { thread, error ->
                    delegatedThread = thread
                    delegatedError = error
                },
                logException = { throw IllegalStateException("logger failed") },
                launchCrashScreen = { throw RuntimeException("binder transaction failed") },
            )
        val boom = IllegalArgumentException("fatal crash")
        val currentThread = Thread.currentThread()

        handler.uncaughtException(currentThread, boom)

        assertSame(currentThread, delegatedThread)
        assertSame(boom, delegatedError)
    }

    @Test
    fun formatStackTraceForIntentTruncatesOversizedTracesToSafeBinderLimit() {
        val hugeMessage = "x".repeat(GlobalExceptionHandler.MAX_INTENT_STACK_TRACE_CHARS + 4096)
        val formatted = GlobalExceptionHandler.formatStackTraceForIntent(RuntimeException(hugeMessage))

        assertEquals(GlobalExceptionHandler.MAX_INTENT_STACK_TRACE_CHARS, formatted.length)
        assertTrue(formatted.startsWith("java.lang.RuntimeException:"))
    }
}
