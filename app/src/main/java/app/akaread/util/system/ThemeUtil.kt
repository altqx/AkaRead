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
        val lightTheme = prefs.getString(PreferenceKeys.lightTheme, "DEFAULT")
        val darkTheme = prefs.getString(PreferenceKeys.darkTheme, "DEFAULT")

        prefs.edit {
            putString(
                PreferenceKeys.lightTheme,
                when (lightTheme) {
                    "SPRING" -> Themes.SPRING_AND_DUSK
                    "STRAWBERRY_DAIQUIRI" -> Themes.STRAWBERRIES
                    else -> null
                }?.name,
            )
            putString(
                PreferenceKeys.darkTheme,
                when (darkTheme) {
                    "DUSK" -> Themes.SPRING_AND_DUSK
                    "CHOCOLATE_STRAWBERRIES" -> Themes.STRAWBERRIES
                    else -> null
                }?.name,
            )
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
        val bg = array.getColor(0, 0)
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
    // Using a try catch in case I start to remove themes
    return try {
        (
            if ((applicationContext.isInNightMode() || preferences.nightMode().get() == AppCompatDelegate.MODE_NIGHT_YES) &&
                preferences.nightMode().get() != AppCompatDelegate.MODE_NIGHT_NO
            ) {
                preferences.darkTheme()
            } else {
                preferences.lightTheme()
            }
        ).get()
    } catch (e: Exception) {
        ThemeUtil.convertNewThemes(preferences.context)
        getPrefTheme(preferences)
    }
}
