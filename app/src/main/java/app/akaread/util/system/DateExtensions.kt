package app.akaread.util.system

import android.content.Context
import android.text.format.DateUtils
import app.akaread.R
import app.akaread.data.preference.PreferencesHelper
import app.akaread.di.AppGraph
import app.akaread.util.lang.relativeDayDifference
import app.akaread.util.lang.toTimestampString
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

val Long.timeSpanFromNow: String
    get() = DateUtils.getRelativeTimeSpanString(this).toString()

fun Long.timeSpanFromNow(
    context: Context,
    preferences: PreferencesHelper? = null,
    includeTime: Boolean = false,
    nowMillis: Long = System.currentTimeMillis(),
): String {
    if (this <= 0L) {
        return context.getString(R.string.a_while_ago).lowercase(Locale.ROOT)
    }
    val prefs = preferences ?: AppGraph.get().preferencesHelper
    return formatRelativeDayOrDate(
        context = context,
        preferences = prefs,
        nowMillis = nowMillis,
        includeTime = includeTime,
        useSubDaySpanForToday = true,
    )
}

fun Long.relativeDayFromNow(
    context: Context,
    preferences: PreferencesHelper,
    nowMillis: Long = System.currentTimeMillis(),
): String =
    formatRelativeDayOrDate(
        context = context,
        preferences = preferences,
        nowMillis = nowMillis,
    )

private fun Long.formatRelativeDayOrDate(
    context: Context,
    preferences: PreferencesHelper,
    nowMillis: Long,
    includeTime: Boolean = false,
    useSubDaySpanForToday: Boolean = false,
): String {
    val dayDiff = relativeDayDifference(this, nowMillis, preferences.relativeTime().get())
    if (dayDiff != null) {
        return when {
            dayDiff < 0 -> {
                val days = (-dayDiff).toInt()
                context.resources.getQuantityString(R.plurals.upcoming_relative_time, days, days)
            }
            dayDiff == 0L -> {
                if (useSubDaySpanForToday && (nowMillis - this) in 0 until DateUtils.DAY_IN_MILLIS) {
                    DateUtils.getRelativeTimeSpanString(this, nowMillis, DateUtils.MINUTE_IN_MILLIS).toString()
                } else {
                    context.getString(R.string.relative_time_today)
                }
            }
            else -> {
                val days = dayDiff.toInt()
                context.resources.getQuantityString(R.plurals.relative_time, days, days)
            }
        }
    }
    val date = Date(this)
    val dateFormatter = preferences.dateFormat()
    return if (includeTime) {
        date.toTimestampString(dateFormatter, preferences.timeFormat())
    } else {
        dateFormatter.format(date)
    }
}

fun Context.timeSpanFromNow(
    res: Int,
    time: Long,
    preferences: PreferencesHelper? = null,
    includeTime: Boolean = false,
) = getString(res, time.timeSpanFromNow(this, preferences, includeTime))

/**
 * Convert local time millisecond value to Calendar instance in UTC
 *
 * @return UTC Calendar instance at supplied time. Null if time is 0.
 */
fun Long.toUtcCalendar(): Calendar? {
    if (this == 0L) {
        return null
    }
    val rawCalendar =
        Calendar.getInstance().apply {
            timeInMillis = this@toUtcCalendar
        }
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(
            rawCalendar.get(Calendar.YEAR),
            rawCalendar.get(Calendar.MONTH),
            rawCalendar.get(Calendar.DAY_OF_MONTH),
            rawCalendar.get(Calendar.HOUR_OF_DAY),
            rawCalendar.get(Calendar.MINUTE),
            rawCalendar.get(Calendar.SECOND),
        )
    }
}

/**
 * Convert UTC time millisecond to Calendar instance in local time zone
 *
 * @return local Calendar instance at supplied UTC time. Null if time is 0.
 */
fun Long.toLocalCalendar(): Calendar? {
    if (this == 0L) {
        return null
    }
    val rawCalendar =
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = this@toLocalCalendar
        }
    return Calendar.getInstance().apply {
        clear()
        set(
            rawCalendar.get(Calendar.YEAR),
            rawCalendar.get(Calendar.MONTH),
            rawCalendar.get(Calendar.DAY_OF_MONTH),
            rawCalendar.get(Calendar.HOUR_OF_DAY),
            rawCalendar.get(Calendar.MINUTE),
            rawCalendar.get(Calendar.SECOND),
        )
    }
}
