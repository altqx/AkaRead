package eu.kanade.tachiyomi.ui.reader

class ReadingSessionTimer(
    private val clockMs: () -> Long,
    private val maxSegmentDurationMs: Long = MAX_SEGMENT_DURATION_MS,
) {
    private var startedAtMs: Long? = null
    private var accumulatedMs: Long = 0L
    private var active: Boolean = false

    @Synchronized
    fun restart() {
        accumulatedMs = 0L
        startedAtMs = clockMs()
        active = true
    }

    @Synchronized
    fun resume() {
        if (active && startedAtMs != null) return
        active = true
        startedAtMs = clockMs()
    }

    @Synchronized
    fun pause() {
        startedAtMs?.let { start ->
            accumulatedMs += clampedDelta(start, clockMs())
            startedAtMs = null
        }
        active = false
    }

    @Synchronized
    fun flush(
        keepRunning: Boolean = false,
        incognito: Boolean = false,
    ): Long {
        val now = clockMs()
        val elapsed = startedAtMs?.let { clampedDelta(it, now) } ?: 0L
        val total = accumulatedMs + elapsed
        accumulatedMs = 0L
        if (keepRunning && active && !incognito) {
            startedAtMs = now
        } else {
            startedAtMs = null
            active = false
        }
        return if (incognito) 0L else total
    }

    @Synchronized
    fun reset() {
        accumulatedMs = 0L
        startedAtMs = null
        active = false
    }

    private fun clampedDelta(
        startMs: Long,
        endMs: Long,
    ): Long {
        if (endMs <= startMs) return 0L
        return (endMs - startMs).coerceAtMost(maxSegmentDurationMs)
    }

    companion object {
        const val MAX_SEGMENT_DURATION_MS: Long = 2L * 60L * 60L * 1000L
    }
}
