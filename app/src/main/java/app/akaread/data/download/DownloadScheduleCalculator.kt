package app.akaread.data.download

import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

data class DownloadScheduleWindowState(
    val isInsideWindow: Boolean,
    val delayUntilStartMs: Long,
    val remainingWindowMs: Long,
    val nextStartTime: ZonedDateTime?,
)

object DownloadScheduleCalculator {
    const val MINUTES_PER_DAY = 24 * 60

    fun evaluate(
        now: ZonedDateTime,
        startMinutes: Int,
        endMinutes: Int,
    ): DownloadScheduleWindowState {
        val normStart = startMinutes.floorMod(MINUTES_PER_DAY)
        val normEnd = endMinutes.floorMod(MINUTES_PER_DAY)
        if (normStart == normEnd) {
            return DownloadScheduleWindowState(
                isInsideWindow = true,
                delayUntilStartMs = 0L,
                remainingWindowMs = Long.MAX_VALUE,
                nextStartTime = null,
            )
        }

        val zone = now.zone
        val today = now.toLocalDate()
        val startTime = LocalTime.of(normStart / 60, normStart % 60)
        val endTime = LocalTime.of(normEnd / 60, normEnd % 60)

        val candidateWindows =
            if (normStart < normEnd) {
                listOf(
                    windowFor(today.minusDays(1), startTime, today.minusDays(1), endTime, zone),
                    windowFor(today, startTime, today, endTime, zone),
                    windowFor(today.plusDays(1), startTime, today.plusDays(1), endTime, zone),
                )
            } else {
                listOf(
                    windowFor(today.minusDays(1), startTime, today, endTime, zone),
                    windowFor(today, startTime, today.plusDays(1), endTime, zone),
                    windowFor(today.plusDays(1), startTime, today.plusDays(2), endTime, zone),
                )
            }

        val activeWindow = candidateWindows.firstOrNull { (start, end) -> !now.isBefore(start) && now.isBefore(end) }
        if (activeWindow != null) {
            val remainingMs = Duration.between(now, activeWindow.second).toMillis().coerceAtLeast(0L)
            return DownloadScheduleWindowState(
                isInsideWindow = true,
                delayUntilStartMs = 0L,
                remainingWindowMs = remainingMs,
                nextStartTime = null,
            )
        }

        val nextStart = candidateWindows.first { (start, _) -> start.isAfter(now) }.first
        val delayMs = Duration.between(now, nextStart).toMillis().coerceAtLeast(0L)
        return DownloadScheduleWindowState(
            isInsideWindow = false,
            delayUntilStartMs = delayMs,
            remainingWindowMs = 0L,
            nextStartTime = nextStart,
        )
    }

    fun formatMinutes(minutes: Int): String {
        val norm = minutes.floorMod(MINUTES_PER_DAY)
        return String.format("%02d:%02d", norm / 60, norm % 60)
    }

    private fun windowFor(
        startDate: LocalDate,
        startTime: LocalTime,
        endDate: LocalDate,
        endTime: LocalTime,
        zone: java.time.ZoneId,
    ): Pair<ZonedDateTime, ZonedDateTime> =
        ZonedDateTime.of(startDate, startTime, zone) to ZonedDateTime.of(endDate, endTime, zone)

    private fun Int.floorMod(mod: Int): Int {
        val r = this % mod
        return if (r < 0) r + mod else r
    }
}
