package app.akaread.ui.base.activity

import android.content.res.Resources
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import app.akaread.data.preference.PreferencesHelper
import app.akaread.di.fromAppGraph
import app.akaread.ui.eink.TrueEinkActivityHelper
import app.akaread.util.system.getThemeWithExtras
import app.akaread.util.system.setLocaleByAppCompat
import app.akaread.util.system.setThemeByPref

abstract class BaseThemedActivity : AppCompatActivity() {
    val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }
    private var updatedTheme: Resources.Theme? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        setLocaleByAppCompat()
        updatedTheme = null
        setThemeByPref(preferences)
        super.onCreate(savedInstanceState)
        TrueEinkActivityHelper.applyToActivity(this, preferences.trueEinkMode().get())
    }

    override fun getTheme(): Resources.Theme {
        val newTheme = getThemeWithExtras(super.getTheme(), preferences, updatedTheme)
        updatedTheme = newTheme
        return newTheme
    }
}
