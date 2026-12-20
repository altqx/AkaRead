package eu.kanade.tachiyomi.util.system

import android.content.Context
import android.text.format.DateUtils
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.util.lang.relativeDayDifference
import eu.kanade.tachiyomi.util.lang.toTimestampString
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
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
    val prefs = preferences ?: Injekt.get()
    val dayDiff = relativeDayDifference(this, nowMillis, prefs.relativeTime().get())
    if (dayDiff != null) {
        return when {
            dayDiff < 0 -> {
                val days = (-dayDiff).toInt()
                context.resources.getQuantityString(R.plurals.upcoming_relative_time, days, days)
            }
            dayDiff == 0L -> {
                val elapsedMillis = nowMillis - this
                if (elapsedMillis in 0 until DateUtils.DAY_IN_MILLIS) {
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
    val dateFormatter = prefs.dateFormat()
    return if (includeTime) {
        date.toTimestampString(dateFormatter, prefs.timeFormat())
    } else {
        dateFormatter.format(date)
    }
}

fun Long.relativeDayFromNow(
    context: Context,
    preferences: PreferencesHelper,
    nowMillis: Long = System.currentTimeMillis(),
): String {
    val dayDiff = relativeDayDifference(this, nowMillis, preferences.relativeTime().get())
    if (dayDiff != null) {
        return when {
            dayDiff < 0 -> {
                val days = (-dayDiff).toInt()
                context.resources.getQuantityString(R.plurals.upcoming_relative_time, days, days)
            }
            dayDiff == 0L -> context.getString(R.string.relative_time_today)
            else -> {
                val days = dayDiff.toInt()
                context.resources.getQuantityString(R.plurals.relative_time, days, days)
            }
        }
    }
    return preferences.dateFormat().format(Date(this))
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
