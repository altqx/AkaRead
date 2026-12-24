package app.akaread.ui.base.activity

import android.content.res.Resources
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.viewbinding.ViewBinding
import app.akaread.data.preference.PreferencesHelper
import app.akaread.di.fromAppGraph
import app.akaread.ui.eink.TrueEinkActivityHelper
import app.akaread.ui.main.SearchActivity
import app.akaread.ui.security.SecureActivityDelegate
import app.akaread.util.system.getThemeWithExtras
import app.akaread.util.system.setLocaleByAppCompat
import app.akaread.util.system.setThemeByPref

abstract class BaseActivity<VB : ViewBinding> : AppCompatActivity() {
    val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }
    lateinit var binding: VB
    val isBindingInitialized get() = this::binding.isInitialized

    private var updatedTheme: Resources.Theme? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        setLocaleByAppCompat()
        updatedTheme = null
        setThemeByPref(preferences)
        super.onCreate(savedInstanceState)
        TrueEinkActivityHelper.applyToActivity(this, preferences.trueEinkMode().get())
        SecureActivityDelegate.setSecure(this)
    }

    override fun onResume() {
        super.onResume()
        if (this !is SearchActivity) {
            SecureActivityDelegate.promptLockIfNeeded(this)
        }
    }

    override fun getTheme(): Resources.Theme {
        val newTheme = getThemeWithExtras(super.getTheme(), preferences, updatedTheme)
        updatedTheme = newTheme
        return newTheme
    }
}
