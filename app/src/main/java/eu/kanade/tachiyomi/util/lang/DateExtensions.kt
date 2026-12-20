package eu.kanade.tachiyomi.util.lang

import java.text.DateFormat
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale

fun Date.toTimestampString(
    dateFormatter: DateFormat,
    timeFormatter: DateFormat = DateFormat.getTimeInstance(DateFormat.SHORT),
): String {
    val date = dateFormatter.format(this)
    val time = timeFormatter.format(this)
    return "$date $time"
}

fun dateTimeFormatterFor(
    pattern: String = "",
    locale: Locale = Locale.getDefault(),
): DateTimeFormatter =
    when (pattern) {
        "" -> DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale)
        else -> DateTimeFormatter.ofPattern(pattern, locale)
    }

fun resolveUse24Hour(
    isFollowLanguage: Boolean,
    isFollowSystem: Boolean,
    is24HourSystem: Boolean,
    force24Hour: Boolean,
): Boolean? =
    when {
        isFollowLanguage -> null
        isFollowSystem -> is24HourSystem
        else -> force24Hour
    }

fun textDateFormatFor(
    pattern: String = "",
    locale: Locale = Locale.getDefault(),
): DateFormat =
    when (pattern) {
        "" -> DateFormat.getDateInstance(DateFormat.SHORT, locale)
        else -> SimpleDateFormat(pattern, locale)
    }

fun textTimeFormatFor(
    use24Hours: Boolean?,
    locale: Locale = Locale.getDefault(),
    bestPattern: String? = null,
): DateFormat {
    if (use24Hours == null) {
        return DateFormat.getTimeInstance(DateFormat.SHORT, locale)
    }
    val fallbackPattern = if (use24Hours) "HH:mm" else "h:mm a"
    val pattern = bestPattern ?: fallbackPattern
    return try {
        SimpleDateFormat(pattern, locale)
    } catch (_: IllegalArgumentException) {
        SimpleDateFormat(fallbackPattern, locale)
    }
}

fun relativeDayDifference(
    targetDate: LocalDate,
    today: LocalDate,
    relativeDays: Int,
): Long? {
    if (relativeDays <= 0) return null
    val difference = ChronoUnit.DAYS.between(targetDate, today)
    return if (difference in -(relativeDays.toLong() - 1) until relativeDays.toLong()) {
        difference
    } else {
        null
    }
}

fun relativeDayDifference(
    epochMillis: Long,
    nowMillis: Long,
    relativeDays: Int,
    zoneId: ZoneId = ZoneId.systemDefault(),
): Long? {
    val targetDate = Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDate()
    val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
    return relativeDayDifference(targetDate, today, relativeDays)
}

fun formatAbsoluteDate(
    epochMillis: Long,
    pattern: String = "",
    locale: Locale = Locale.getDefault(),
    zoneId: ZoneId = ZoneId.systemDefault(),
): String =
    dateTimeFormatterFor(pattern, locale)
        .format(Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDate())
