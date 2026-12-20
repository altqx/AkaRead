package app.akaread.util.system

import androidx.work.WorkInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class DataSyncTimeoutGuardTest {
    @Test
    fun softLimitBoundaryAndRemainingBudgetAreExact() {
        val expectedLimitMs = TimeUnit.HOURS.toMillis(5) + TimeUnit.MINUTES.toMillis(45)
        assertEquals(expectedLimitMs, DATA_SYNC_FGS_SOFT_LIMIT_MS)

        val startedAt = 10_000L

        assertFalse(hasExceededDataSyncSoftLimit(startedAt, startedAt))
        assertFalse(hasExceededDataSyncSoftLimit(startedAt, startedAt + expectedLimitMs - 1L))
        assertEquals(1L, remainingDataSyncBudgetMs(startedAt, startedAt + expectedLimitMs - 1L))

        assertTrue(hasExceededDataSyncSoftLimit(startedAt, startedAt + expectedLimitMs))
        assertEquals(0L, remainingDataSyncBudgetMs(startedAt, startedAt + expectedLimitMs))

        assertTrue(hasExceededDataSyncSoftLimit(startedAt, startedAt + TimeUnit.HOURS.toMillis(6)))
        assertEquals(0L, remainingDataSyncBudgetMs(startedAt, startedAt + TimeUnit.HOURS.toMillis(6)))
    }

    @Test
    fun negativeElapsedClockSkewAndOverflowAreHandledSafely() {
        val startedAt = 50_000L

        assertFalse(hasExceededDataSyncSoftLimit(startedAt, startedAt - 1L))
        assertFalse(hasExceededDataSyncSoftLimit(startedAt, 0L))
        assertEquals(DATA_SYNC_FGS_SOFT_LIMIT_MS, remainingDataSyncBudgetMs(startedAt, startedAt - 5_000L))

        assertTrue(hasExceededDataSyncSoftLimit(Long.MIN_VALUE, 1_000L))
        assertEquals(0L, remainingDataSyncBudgetMs(Long.MIN_VALUE, 1_000L))

        assertTrue(hasExceededDataSyncSoftLimit(startedAt, startedAt, limitMs = 0L))
        assertEquals(0L, remainingDataSyncBudgetMs(startedAt, startedAt, limitMs = -1L))
    }

    @Test
    fun guardTracksClockAndRecognizesFgsTimeoutStopReason() {
        var now = 1_000L
        val guard = DataSyncTimeoutGuard(limitMs = 60_000L, clock = { now })

        assertEquals(1_000L, guard.startedAtElapsedMs)
        assertFalse(guard.isExceeded())
        assertEquals(60_000L, guard.remainingMs())

        now = 60_999L
        assertFalse(guard.isExceeded())
        assertEquals(1L, guard.remainingMs())

        now = 61_000L
        assertTrue(guard.isExceeded())
        assertEquals(0L, guard.remainingMs())

        assertTrue(isDataSyncTimeoutStopReason(WorkInfo.STOP_REASON_FOREGROUND_SERVICE_TIMEOUT))
        assertFalse(isDataSyncTimeoutStopReason(WorkInfo.STOP_REASON_NOT_STOPPED))
        assertFalse(isDataSyncTimeoutStopReason(WorkInfo.STOP_REASON_CANCELLED_BY_APP))
        assertFalse(isDataSyncTimeoutStopReason(WorkInfo.STOP_REASON_TIMEOUT))
    }
}
