package app.akaread.crash

import android.content.Context
import java.io.File

class ExtensionSafeMode internal constructor(
    private val baseDir: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val flagFile: File
        get() = File(baseDir, FLAG_FILE_NAME)

    private val crashLogFile: File
        get() = File(baseDir, CRASH_TIMESTAMPS_FILE_NAME)

    fun isEnabled(): Boolean = flagFile.isFile

    fun enable() {
        baseDir.mkdirs()
        val tmp = File(baseDir, "$FLAG_FILE_NAME.${System.nanoTime()}.tmp")
        try {
            tmp.writeText(clock().toString(), Charsets.UTF_8)
            if (!tmp.renameTo(flagFile)) {
                flagFile.writeText(clock().toString(), Charsets.UTF_8)
                tmp.delete()
            }
        } catch (_: Throwable) {
            runCatching { tmp.delete() }
            runCatching { flagFile.writeText(clock().toString(), Charsets.UTF_8) }
        }
    }

    fun disable() {
        runCatching { flagFile.delete() }
        runCatching { crashLogFile.delete() }
    }

    fun recordCrash(processStartMs: Long = 0L) {
        val now = clock()
        if (processStartMs > 0L && now - processStartMs > STARTUP_WINDOW_MS) {
            return
        }
        baseDir.mkdirs()
        val recent =
            readCrashTimestamps()
                .filter { now - it in 0L..CRASH_LOOP_WINDOW_MS }
                .takeLast(MAX_STORED_TIMESTAMPS - 1) + now
        val tmp = File(baseDir, "$CRASH_TIMESTAMPS_FILE_NAME.${System.nanoTime()}.tmp")
        try {
            tmp.writeText(recent.joinToString("\n"), Charsets.UTF_8)
            if (!tmp.renameTo(crashLogFile)) {
                crashLogFile.writeText(recent.joinToString("\n"), Charsets.UTF_8)
                tmp.delete()
            }
        } catch (_: Throwable) {
            runCatching { tmp.delete() }
        }
    }

    fun shouldSuggestSafeMode(): Boolean {
        val now = clock()
        val recentCount = readCrashTimestamps().count { now - it in 0L..CRASH_LOOP_WINDOW_MS }
        return recentCount >= CRASH_LOOP_THRESHOLD
    }

    private fun readCrashTimestamps(): List<Long> {
        if (!crashLogFile.isFile) return emptyList()
        return runCatching {
            crashLogFile
                .readLines(Charsets.UTF_8)
                .mapNotNull { it.trim().toLongOrNull() }
        }.getOrDefault(emptyList())
    }

    companion object {
        const val ACTION_SAFE_MODE = "app.akaread.action.SAFE_MODE"
        const val EXTRA_START_IN_SAFE_MODE = "app.akaread.extra.START_IN_SAFE_MODE"

        internal const val FLAG_FILE_NAME = "extension_safe_mode.flag"
        internal const val CRASH_TIMESTAMPS_FILE_NAME = "startup_crash_timestamps.txt"
        internal const val STARTUP_WINDOW_MS = 15_000L
        internal const val CRASH_LOOP_WINDOW_MS = 60_000L
        internal const val CRASH_LOOP_THRESHOLD = 2
        private const val MAX_STORED_TIMESTAMPS = 5

        @Volatile
        private var processStartMs: Long = System.currentTimeMillis()

        fun markProcessStarted(nowMs: Long = System.currentTimeMillis()) {
            processStartMs = nowMs
        }

        private fun forContext(context: Context): ExtensionSafeMode =
            ExtensionSafeMode(context.applicationContext.noBackupFilesDir)

        fun isEnabled(context: Context): Boolean = forContext(context).isEnabled()

        fun enable(context: Context) = forContext(context).enable()

        fun disable(context: Context) = forContext(context).disable()

        fun recordCrash(context: Context) = forContext(context).recordCrash(processStartMs)

        fun shouldSuggestSafeMode(context: Context): Boolean = forContext(context).shouldSuggestSafeMode()
    }
}
