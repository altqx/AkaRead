package app.akaread.util.system

import android.content.Context
import android.content.res.Resources
import android.graphics.Color
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import app.akaread.R
import app.akaread.data.preference.PreferenceKeys
import app.akaread.data.preference.PreferencesHelper
import app.akaread.di.fromAppGraph
import app.akaread.ui.reader.settings.ReaderBackgroundColor

object ThemeUtil {
    /** Migration method */
    fun convertNewThemes(context: Context) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val validNames = Themes.entries.mapTo(HashSet()) { it.name }
        val lightTheme =
            try {
                prefs.getString(PreferenceKeys.lightTheme, null)
            } catch (_: ClassCastException) {
                null
            }
        val darkTheme =
            try {
                prefs.getString(PreferenceKeys.darkTheme, null)
            } catch (_: ClassCastException) {
                null
            }
        val lightCorrupt = prefs.contains(PreferenceKeys.lightTheme) && lightTheme == null
        val darkCorrupt = prefs.contains(PreferenceKeys.darkTheme) && darkTheme == null

        val mappedLight =
            when (lightTheme) {
                "SPRING" -> Themes.SPRING_AND_DUSK.name
                "STRAWBERRY_DAIQUIRI" -> Themes.STRAWBERRIES.name
                else -> lightTheme?.takeIf { it in validNames }
            }
        val mappedDark =
            when (darkTheme) {
                "DUSK" -> Themes.SPRING_AND_DUSK.name
                "CHOCOLATE_STRAWBERRIES" -> Themes.STRAWBERRIES.name
                else -> darkTheme?.takeIf { it in validNames }
            }

        val updateLight = lightCorrupt || mappedLight != lightTheme
        val updateDark = darkCorrupt || mappedDark != darkTheme
        if (!updateLight && !updateDark) return

        prefs.edit {
            if (updateLight) {
                if (mappedLight != null) {
                    putString(PreferenceKeys.lightTheme, mappedLight)
                } else {
                    remove(PreferenceKeys.lightTheme)
                }
            }
            if (updateDark) {
                if (mappedDark != null) {
                    putString(PreferenceKeys.darkTheme, mappedDark)
                } else {
                    remove(PreferenceKeys.darkTheme)
                }
            }
        }
    }

    fun isPitchBlack(context: Context): Boolean {
        val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }
        return context.isInNightMode() && preferences.themeDarkAmoled().get()
    }

    fun readerBackgroundColor(theme: Int): Int =
        when (ReaderBackgroundColor.fromPreference(theme)) {
            ReaderBackgroundColor.GRAY -> Color.rgb(32, 33, 37)
            ReaderBackgroundColor.BLACK -> Color.BLACK
            else -> Color.WHITE
        }
}

fun AppCompatActivity.setThemeByPref(preferences: PreferencesHelper) {
    setTheme(getPrefTheme(preferences).styleRes)
}

fun AppCompatActivity.getThemeWithExtras(
    theme: Resources.Theme,
    preferences: PreferencesHelper,
    oldTheme: Resources.Theme?,
): Resources.Theme {
    val useAmoled =
        (isInNightMode() || preferences.nightMode().get() == AppCompatDelegate.MODE_NIGHT_YES) &&
            preferences.themeDarkAmoled().get()
    if (oldTheme != null && useAmoled) {
        val array = oldTheme.obtainStyledAttributes(intArrayOf(R.attr.background))
        val bg =
            try {
                array.getColor(0, 0)
            } finally {
                array.recycle()
            }
        if (bg == Color.BLACK) {
            return oldTheme
        }
    }
    if (useAmoled) {
        val overlayStyle =
            if (preferences.themeColoredAmoled().get()) {
                R.style.ThemeOverlay_AkaRead_ColoredAmoled
            } else {
                R.style.ThemeOverlay_Tachiyomi_Amoled
            }
        theme.applyStyle(overlayStyle, true)
    }
    return theme
}

fun Context.getPrefTheme(preferences: PreferencesHelper): Themes {
    val themePref =
        try {
            if ((applicationContext.isInNightMode() || preferences.nightMode().get() == AppCompatDelegate.MODE_NIGHT_YES) &&
                preferences.nightMode().get() != AppCompatDelegate.MODE_NIGHT_NO
            ) {
                preferences.darkTheme()
            } else {
                preferences.lightTheme()
            }
        } catch (_: Exception) {
            return Themes.DEFAULT
        }
    return try {
        themePref.get()
    } catch (_: Exception) {
        ThemeUtil.convertNewThemes(preferences.context)
        try {
            themePref.get()
        } catch (_: Exception) {
            themePref.defaultValue
        }
    }
}
