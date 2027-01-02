package app.akaread.ui.reader

import app.akaread.core.model.ReadingSession

class OutlierClampedSessionTracker(
    private val monotonicClockMs: () -> Long,
    private val wallClockMs: () -> Long = { System.currentTimeMillis() },
    private val minPageDwellMs: Long = MIN_PAGE_DWELL_MS,
    private val maxPageDwellMs: Long = MAX_PAGE_DWELL_MS,
    private val batchFlushTurns: Int = DEFAULT_BATCH_FLUSH_TURNS,
    private val onBatchFlush: (ReadingSession) -> Unit = {},
) {
    private var activeSeriesId: Long? = null
    private var activeChapterId: Long? = null
    private var activePageIndex: Int? = null
    private var pageEnteredMonotonicMs: Long? = null
    private var currentPageRawDwellMs: Long = 0L
    private var sessionStartedWallMs: Long? = null
    private var accumulatedClampedMs: Long = 0L
    private var pendingPagesTurned: Int = 0
    private var frozen: Boolean = false

    @Synchronized
    fun startChapter(
        seriesId: Long,
        chapterId: Long,
        initialPageIndex: Int,
        isSeriesCompleted: Boolean,
        freezeFinishedSeries: Boolean,
        incognito: Boolean = false,
    ): ReadingSession? {
        val flushed = flushLocked(keepRunning = false, incognito = incognito)
        if (incognito || (freezeFinishedSeries && isSeriesCompleted)) {
            frozen = true
            clearStateLocked()
            return flushed
        }
        frozen = false
        activeSeriesId = seriesId
        activeChapterId = chapterId
        activePageIndex = initialPageIndex
        pageEnteredMonotonicMs = monotonicClockMs()
        currentPageRawDwellMs = 0L
        sessionStartedWallMs = wallClockMs()
        accumulatedClampedMs = 0L
        pendingPagesTurned = 0
        return flushed
    }

    @Synchronized
    fun onPageSelected(pageIndex: Int): ReadingSession? {
        if (frozen || activeChapterId == null) return null
        if (activePageIndex == pageIndex) return null

        val nowMonotonic = monotonicClockMs()
        settleCurrentPageLocked(nowMonotonic)
        activePageIndex = pageIndex
        pageEnteredMonotonicMs = nowMonotonic
        if (sessionStartedWallMs == null) {
            sessionStartedWallMs = wallClockMs()
        }

        if (pendingPagesTurned >= batchFlushTurns) {
            val batch =
                buildAndClearBatchLocked(
                    keepRunning = true,
                    keepTimerRunning = true,
                    nowMonotonic = nowMonotonic,
                )
            if (batch != null) {
                onBatchFlush(batch)
            }
            return batch
        }
        return null
    }

    @Synchronized
    fun pause() {
        val enteredAt = pageEnteredMonotonicMs ?: return
        if (frozen) return
        currentPageRawDwellMs += (monotonicClockMs() - enteredAt).coerceAtLeast(0L)
        pageEnteredMonotonicMs = null
    }

    @Synchronized
    fun resume() {
        if (frozen || activeChapterId == null) return
        if (pageEnteredMonotonicMs == null) {
            pageEnteredMonotonicMs = monotonicClockMs()
            if (sessionStartedWallMs == null) {
                sessionStartedWallMs = wallClockMs()
            }
        }
    }

    @Synchronized
    fun flush(
        keepRunning: Boolean = false,
        incognito: Boolean = false,
    ): ReadingSession? = flushLocked(keepRunning = keepRunning, incognito = incognito)

    @Synchronized
    fun reset() {
        frozen = false
        clearStateLocked()
    }

    private fun flushLocked(
        keepRunning: Boolean,
        incognito: Boolean,
    ): ReadingSession? {
        if (frozen || incognito || activeSeriesId == null || activeChapterId == null) {
            if (!keepRunning || incognito) {
                clearStateLocked()
            }
            return null
        }
        val nowMonotonic = monotonicClockMs()
        val wasRunning = pageEnteredMonotonicMs != null
        settleCurrentPageLocked(nowMonotonic)
        return buildAndClearBatchLocked(
            keepRunning = keepRunning,
            keepTimerRunning = keepRunning && wasRunning,
            nowMonotonic = nowMonotonic,
        )
    }

    private fun settleCurrentPageLocked(nowMonotonic: Long) {
        val activeElapsed =
            pageEnteredMonotonicMs?.let { enteredAt ->
                (nowMonotonic - enteredAt).coerceAtLeast(0L)
            } ?: 0L
        val rawDwell = currentPageRawDwellMs + activeElapsed
        currentPageRawDwellMs = 0L
        if (rawDwell < minPageDwellMs) {
            return
        }
        accumulatedClampedMs += rawDwell.coerceAtMost(maxPageDwellMs)
        pendingPagesTurned += 1
    }

    private fun buildAndClearBatchLocked(
        keepRunning: Boolean,
        keepTimerRunning: Boolean,
        nowMonotonic: Long,
    ): ReadingSession? {
        val seriesId = activeSeriesId
        val chapterId = activeChapterId
        val nowWall = wallClockMs()
        val session =
            if (seriesId != null && chapterId != null && accumulatedClampedMs > 0L && pendingPagesTurned > 0) {
                val started = sessionStartedWallMs ?: nowWall
                val ended = nowWall.coerceAtLeast(started)
                ReadingSession(
                    seriesId = seriesId,
                    chapterId = chapterId,
                    startedAt = started,
                    endedAt = ended,
                    durationMs = accumulatedClampedMs,
                    pagesTurned = pendingPagesTurned,
                )
            } else {
                null
            }

        accumulatedClampedMs = 0L
        pendingPagesTurned = 0
        if (keepRunning && seriesId != null && chapterId != null) {
            if (keepTimerRunning) {
                pageEnteredMonotonicMs = nowMonotonic
                sessionStartedWallMs = nowWall
            } else {
                pageEnteredMonotonicMs = null
                sessionStartedWallMs = null
            }
        } else {
            clearStateLocked()
        }
        return session
    }

    private fun clearStateLocked() {
        activeSeriesId = null
        activeChapterId = null
        activePageIndex = null
        pageEnteredMonotonicMs = null
        currentPageRawDwellMs = 0L
        sessionStartedWallMs = null
        accumulatedClampedMs = 0L
        pendingPagesTurned = 0
    }

    companion object {
        const val MIN_PAGE_DWELL_MS: Long = 5_000L
        const val MAX_PAGE_DWELL_MS: Long = 120_000L
        const val DEFAULT_BATCH_FLUSH_TURNS: Int = 50
    }
}
