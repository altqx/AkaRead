package app.akaread.ui.reader.settings

import androidx.annotation.StringRes
import app.akaread.R

enum class ReaderBackgroundColor(
    val prefValue: Int,
    @StringRes val stringRes: Int,
    @StringRes val longStringRes: Int? = null,
) {
    WHITE(0, R.string.white),
    GRAY(4, R.string.gray_background),
    BLACK(1, R.string.black),
    SMART_PAGE(2, R.string.smart_by_page, R.string.smart_based_on_page),
    SMART_THEME(3, R.string.smart_by_theme, R.string.smart_based_on_page_and_theme),
    AMBIENT_EDGE(5, R.string.ambient_edge_background, R.string.ambient_edge_background_long),
    ;

    val isSmartColor get() = this == SMART_PAGE || this == SMART_THEME
    val isAmbientEdge get() = this == AMBIENT_EDGE

    companion object {
        fun indexFromPref(preference: Int) = entries.indexOf(fromPreference(preference))

        fun fromPreference(preference: Int): ReaderBackgroundColor = entries.find { it.prefValue == preference } ?: SMART_PAGE
    }
}
