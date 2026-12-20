package eu.kanade.tachiyomi.data.preference

import androidx.annotation.StringRes
import eu.kanade.tachiyomi.R

// Library
const val MANGA_NON_COMPLETED = "manga_ongoing"
const val MANGA_HAS_UNREAD = "manga_fully_read"
const val MANGA_NON_READ = "manga_started"
const val MANGA_OUTSIDE_RELEASE_PERIOD = "outside_release_period"

const val MARK_DUPLICATE_CHAPTER_READ_NEW = "new"
const val MARK_DUPLICATE_CHAPTER_READ_EXISTING = "existing"

// Device
const val DEVICE_ONLY_ON_WIFI = "wifi"
const val DEVICE_NETWORK_NOT_METERED = "network_not_metered"
const val DEVICE_CHARGING = "ac"
const val DEVICE_BATTERY_NOT_LOW = "battery_not_low"

enum class ChapterSwipeAction(
    @StringRes val titleResId: Int,
) {
    Disabled(R.string.disabled),
    ToggleBookmark(R.string.action_bookmark),
    ToggleRead(R.string.chapter_swipe_toggle_read),
    Download(R.string.download),
    ;

    companion object {
        val DEFAULT_TO_END = ToggleBookmark
        val DEFAULT_TO_START = ToggleRead

        fun fromPreferenceValue(
            raw: String?,
            default: ChapterSwipeAction = Disabled,
        ): ChapterSwipeAction = entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: default
    }
}

object PreferenceValues {
    enum class SecureScreenMode(
        val titleResId: Int,
    ) {
        ALWAYS(R.string.always),
        INCOGNITO(R.string.incognito_mode),
        NEVER(R.string.never),
    }

    enum class ReaderHideThreshold(
        val titleResId: Int,
        val threshold: Int,
    ) {
        HIGHEST(R.string.pref_highest, 5),
        HIGH(R.string.pref_high, 13),
        LOW(R.string.pref_low, 31),
        LOWEST(R.string.pref_lowest, 47),
    }

    enum class MigrationSourceOrder(
        val value: Int,
        @StringRes val titleResId: Int,
    ) {
        Alphabetically(0, R.string.alphabetically),
        MostEntries(1, R.string.most_entries),
        Obsolete(2, R.string.orphaned),
        ;

        companion object {
            fun fromValue(preference: Int) = entries.find { it.value == preference } ?: Alphabetically

            fun fromPreference(pref: PreferencesHelper) = fromValue(pref.migrationSourceOrder().get())
        }
    }

    enum class TimeFormat(
        @StringRes val titleResId: Int,
    ) {
        FOLLOW_LANGUAGE(R.string.follow_language),
        FOLLOW_SYSTEM(R.string.follow_system),
        HOURS_24(R.string.time_24_hours),
        HOURS_12(R.string.time_12_hours),
    }

    object RelativeTime {
        const val OFF = 0
        const val SHORT = 2
        const val LONG = 7

        val entries = listOf(OFF, SHORT, LONG)

        @StringRes
        fun titleResId(days: Int): Int =
            when (days) {
                OFF -> R.string.relative_time_off
                SHORT -> R.string.relative_time_short
                else -> R.string.relative_time_long
            }
    }
}
