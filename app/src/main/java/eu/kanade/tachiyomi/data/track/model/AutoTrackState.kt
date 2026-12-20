package eu.kanade.tachiyomi.data.track.model

import androidx.annotation.StringRes
import eu.kanade.tachiyomi.R

enum class AutoTrackState(
    @StringRes val titleRes: Int,
) {
    ALWAYS(R.string.always),
    ASK(R.string.auto_track_state_ask),
    NEVER(R.string.never),
    ;

    companion object {
        fun fromLegacyBoolean(enabled: Boolean): AutoTrackState = if (enabled) ALWAYS else NEVER

        fun fromPreferenceValue(
            rawValue: String?,
            legacyEnabled: Boolean,
        ): AutoTrackState {
            if (rawValue != null) {
                entries.firstOrNull { it.name.equals(rawValue, ignoreCase = true) }?.let { return it }
            }
            return fromLegacyBoolean(legacyEnabled)
        }
    }
}
