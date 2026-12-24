package app.akaread.ui.reader.settings

import java.util.Calendar
import java.util.Locale

object ScheduledColorFilter {
    const val MINUTES_PER_DAY = 24 * 60
    const val DEFAULT_START_MINUTES = 22 * 60
    const val DEFAULT_END_MINUTES = 6 * 60
    const val DEFAULT_NIGHT_TINT_COLOR = 0x38FF8C32

    fun normalizeMinutesOfDay(minutes: Int): Int = ((minutes % MINUTES_PER_DAY) + MINUTES_PER_DAY) % MINUTES_PER_DAY

    fun isWithinWindow(
        nowMinutes: Int,
        startMinutes: Int = DEFAULT_START_MINUTES,
        endMinutes: Int = DEFAULT_END_MINUTES,
    ): Boolean {
        val now = normalizeMinutesOfDay(nowMinutes)
        val start = normalizeMinutesOfDay(startMinutes)
        val end = normalizeMinutesOfDay(endMinutes)
        return when {
            start == end -> false
            start < end -> now in start until end
            else -> now >= start || now < end
        }
    }

    fun shouldEnableColorFilter(
        manualEnabled: Boolean,
        scheduleEnabled: Boolean,
        nowMinutes: Int,
        startMinutes: Int = DEFAULT_START_MINUTES,
        endMinutes: Int = DEFAULT_END_MINUTES,
    ): Boolean = manualEnabled || (scheduleEnabled && isWithinWindow(nowMinutes, startMinutes, endMinutes))

    fun resolveEffectiveColorFilterValue(
        configuredColor: Int,
        manualEnabled: Boolean,
        scheduledActive: Boolean,
    ): Int =
        if (!manualEnabled && scheduledActive && configuredColor == 0) {
            DEFAULT_NIGHT_TINT_COLOR
        } else {
            configuredColor
        }

    fun currentMinutesOfDay(calendar: Calendar = Calendar.getInstance()): Int =
        calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)

    fun millisUntilNextBoundary(
        nowMinutes: Int,
        nowSecond: Int,
        startMinutes: Int = DEFAULT_START_MINUTES,
        endMinutes: Int = DEFAULT_END_MINUTES,
    ): Long {
        val now = normalizeMinutesOfDay(nowMinutes)
        val start = normalizeMinutesOfDay(startMinutes)
        val end = normalizeMinutesOfDay(endMinutes)
        if (start == end) return 60L * 60L * 1000L

        val nextTarget =
            if (isWithinWindow(now, start, end)) {
                end
            } else {
                start
            }
        var deltaMinutes = nextTarget - now
        if (deltaMinutes <= 0) {
            deltaMinutes += MINUTES_PER_DAY
        }
        val clampedSecond = nowSecond.coerceIn(0, 59)
        val deltaSeconds = deltaMinutes * 60L - clampedSecond
        return deltaSeconds.coerceAtLeast(1L) * 1000L
    }

    fun formatMinutesOfDay(minutes: Int): String {
        val normalized = normalizeMinutesOfDay(minutes)
        return String.format(Locale.US, "%02d:%02d", normalized / 60, normalized % 60)
    }

    fun halfHourOptions(): List<Pair<Int, String>> =
        (0 until MINUTES_PER_DAY step 30).map { minutes ->
            minutes to formatMinutesOfDay(minutes)
        }
}
