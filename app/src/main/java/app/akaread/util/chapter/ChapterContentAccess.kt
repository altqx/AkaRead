package app.akaread.util.chapter

import android.content.Context
import app.akaread.R
import eu.kanade.tachiyomi.source.model.SChapter
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

fun SChapter.ContentAccess.isRestricted(now: Instant = Clock.System.now()): Boolean =
    when (this) {
        SChapter.ContentAccess.Open -> false
        SChapter.ContentAccess.Unlocked -> false
        SChapter.ContentAccess.Locked -> true
        is SChapter.ContentAccess.Scheduled -> unlockAt > now
    }

fun SChapter.ContentAccess.isAccessible(now: Instant = Clock.System.now()): Boolean = !isRestricted(now)

fun SChapter.isRestricted(now: Instant = Clock.System.now()): Boolean = contentAccess.isRestricted(now)

fun SChapter.isAccessible(now: Instant = Clock.System.now()): Boolean = contentAccess.isAccessible(now)

internal sealed interface ScheduledUnlockWindow {
    data object Unlocked : ScheduledUnlockWindow

    data class Minutes(
        val minutes: Long,
    ) : ScheduledUnlockWindow

    data class Hours(
        val hours: Long,
    ) : ScheduledUnlockWindow

    data class Days(
        val days: Long,
    ) : ScheduledUnlockWindow

    data class ShortDate(
        val dateText: String,
    ) : ScheduledUnlockWindow
}

internal fun resolveScheduledUnlockWindow(
    unlockAt: Instant,
    now: Instant = Clock.System.now(),
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): ScheduledUnlockWindow {
    val remaining = unlockAt - now
    if (remaining <= Duration.ZERO) {
        return ScheduledUnlockWindow.Unlocked
    }
    if (remaining < 1.hours) {
        return ScheduledUnlockWindow.Minutes(remaining.inWholeMinutes.coerceAtLeast(1L))
    }
    if (remaining < 1.days) {
        return ScheduledUnlockWindow.Hours(remaining.inWholeHours)
    }
    if (remaining <= 14.days) {
        return ScheduledUnlockWindow.Days(remaining.inWholeDays)
    }
    val date =
        java.time.Instant
            .ofEpochMilli(unlockAt.toEpochMilliseconds())
            .atZone(zone)
            .toLocalDate()
    val formatted = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
    return ScheduledUnlockWindow.ShortDate(formatted)
}

fun formatScheduledUnlock(
    context: Context,
    unlockAt: Instant,
    now: Instant = Clock.System.now(),
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): String =
    when (val window = resolveScheduledUnlockWindow(unlockAt, now, zone, locale)) {
        ScheduledUnlockWindow.Unlocked -> context.getString(R.string.chapter_unlocked)
        is ScheduledUnlockWindow.Minutes -> context.getString(R.string.chapter_unlocks_in_minutes, window.minutes)
        is ScheduledUnlockWindow.Hours -> context.getString(R.string.chapter_unlocks_in_hours, window.hours)
        is ScheduledUnlockWindow.Days -> context.getString(R.string.chapter_unlocks_in_days, window.days)
        is ScheduledUnlockWindow.ShortDate -> context.getString(R.string.chapter_unlocks_on_date, window.dateText)
    }
