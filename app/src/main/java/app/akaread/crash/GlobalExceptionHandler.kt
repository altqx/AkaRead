package app.akaread.crash

import android.content.Context
import android.content.Intent
import timber.log.Timber

class GlobalExceptionHandler internal constructor(
    private val defaultHandler: Thread.UncaughtExceptionHandler,
    private val logException: (Throwable) -> Unit,
    private val launchCrashScreen: (String) -> Unit,
) : Thread.UncaughtExceptionHandler {
    override fun uncaughtException(
        thread: Thread,
        exception: Throwable,
    ) {
        try {
            try {
                logException(exception)
            } catch (_: Throwable) {
            }
            try {
                launchCrashScreen(formatStackTraceForIntent(exception))
            } catch (_: Throwable) {
            }
        } finally {
            defaultHandler.uncaughtException(thread, exception)
        }
    }

    companion object {
        private const val INTENT_EXTRA_STACK_TRACE = "stack_trace"
        internal const val MAX_INTENT_STACK_TRACE_CHARS = 64 * 1024

        fun initialize(
            applicationContext: Context,
            activityToBeLaunched: Class<*>,
        ) {
            val currentHandler = Thread.getDefaultUncaughtExceptionHandler()
            if (currentHandler is GlobalExceptionHandler) return
            val handler =
                GlobalExceptionHandler(
                    defaultHandler = currentHandler ?: Thread.UncaughtExceptionHandler { _, _ -> },
                    logException = { Timber.e(it) },
                    launchCrashScreen = { stackTrace ->
                        runCatching { ExtensionSafeMode.recordCrash(applicationContext) }
                        val intent =
                            Intent(applicationContext, activityToBeLaunched).apply {
                                putExtra(INTENT_EXTRA_STACK_TRACE, stackTrace)
                                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
                                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
                            }
                        applicationContext.startActivity(intent)
                    },
                )
            Thread.setDefaultUncaughtExceptionHandler(handler)
        }

        internal fun formatStackTraceForIntent(exception: Throwable): String {
            val fullTrace = exception.stackTraceToString()
            return if (fullTrace.length <= MAX_INTENT_STACK_TRACE_CHARS) {
                fullTrace
            } else {
                fullTrace.take(MAX_INTENT_STACK_TRACE_CHARS)
            }
        }

        fun getStackTraceFromIntent(intent: Intent): String? = intent.getStringExtra(INTENT_EXTRA_STACK_TRACE)
    }
}
