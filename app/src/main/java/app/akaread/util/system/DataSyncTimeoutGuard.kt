package app.akaread.util.system

import android.os.Build
import android.os.SystemClock
import androidx.work.CoroutineWorker
import androidx.work.WorkInfo
import java.util.concurrent.TimeUnit

// Android 15 (API 35) enforces a 6-hour per-24h cap on FOREGROUND_SERVICE_TYPE_DATA_SYNC.
val DATA_SYNC_FGS_SOFT_LIMIT_MS: Long = TimeUnit.HOURS.toMillis(5) + TimeUnit.MINUTES.toMillis(45)

fun hasExceededDataSyncSoftLimit(
    startedAtElapsedMs: Long,
    nowElapsedMs: Long = SystemClock.elapsedRealtime(),
    limitMs: Long = DATA_SYNC_FGS_SOFT_LIMIT_MS,
): Boolean {
    if (limitMs <= 0L) return true
    if (nowElapsedMs <= startedAtElapsedMs) return false
    val elapsed = nowElapsedMs - startedAtElapsedMs
    return elapsed < 0L || elapsed >= limitMs
}

fun remainingDataSyncBudgetMs(
    startedAtElapsedMs: Long,
    nowElapsedMs: Long = SystemClock.elapsedRealtime(),
    limitMs: Long = DATA_SYNC_FGS_SOFT_LIMIT_MS,
): Long {
    if (limitMs <= 0L) return 0L
    if (nowElapsedMs <= startedAtElapsedMs) return limitMs
    val elapsed = nowElapsedMs - startedAtElapsedMs
    if (elapsed < 0L || elapsed >= limitMs) return 0L
    return limitMs - elapsed
}

fun isDataSyncTimeoutStopReason(stopReason: Int): Boolean =
    stopReason == WorkInfo.STOP_REASON_FOREGROUND_SERVICE_TIMEOUT

fun CoroutineWorker.wasStoppedByDataSyncTimeout(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        isDataSyncTimeoutStopReason(stopReason)

class DataSyncTimeoutGuard(
    private val limitMs: Long = DATA_SYNC_FGS_SOFT_LIMIT_MS,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
    val startedAtElapsedMs: Long = clock()

    fun isExceeded(): Boolean =
        hasExceededDataSyncSoftLimit(
            startedAtElapsedMs = startedAtElapsedMs,
            nowElapsedMs = clock(),
            limitMs = limitMs,
        )

    fun remainingMs(): Long =
        remainingDataSyncBudgetMs(
            startedAtElapsedMs = startedAtElapsedMs,
            nowElapsedMs = clock(),
            limitMs = limitMs,
        )
}
