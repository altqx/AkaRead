package app.akaread.ui.setting

import android.os.Bundle
import android.view.MenuItem
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.preference.Preference
import androidx.preference.PreferenceController
import androidx.preference.PreferenceScreen
import com.bluelinelabs.conductor.ControllerChangeHandler
import com.bluelinelabs.conductor.ControllerChangeType
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.preference.asImmediateFlowIn
import app.akaread.di.AppGraph
import app.akaread.ui.base.controller.BaseController
import app.akaread.ui.main.FloatingSearchInterface
import app.akaread.ui.main.MainActivity
import app.akaread.util.view.BackHandlerControllerInterface
import app.akaread.util.view.activityBinding
import app.akaread.util.view.isControllerVisible
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import java.util.Locale

abstract class SettingsController :
    PreferenceController(),
    BackHandlerControllerInterface {
    var preferenceKey: String? = null
    val preferences: PreferencesHelper = AppGraph.get().preferencesHelper
    val viewScope = MainScope()

    override fun onCreatePreferences(
        savedInstanceState: Bundle?,
        rootKey: String?,
    ) = Unit

    abstract fun setupPreferenceScreen(screen: PreferenceScreen): PreferenceScreen

    open fun onActionViewExpand(item: MenuItem?) { }

    open fun onActionViewCollapse(item: MenuItem?) { }

    open fun getTitle(): String? = preferenceScreen?.title?.toString()

    open fun getSearchTitle(): String? =
        if (this is FloatingSearchInterface) {
            searchTitle(preferenceScreen?.title?.toString()?.lowercase(Locale.ROOT))
        } else {
            null
        }

    fun setTitle() {
        var parentController = parentController
        while (parentController != null) {
            if (parentController is BaseController<*> && parentController.getTitle() != null) {
                return
            }
            parentController = parentController.parentController
        }

        (activity as? AppCompatActivity)?.title = getTitle()
        (activity as? MainActivity)?.searchTitle = getSearchTitle()
        activityBinding?.bigIconLayout?.isVisible = false
    }

    override fun onChangeStarted(
        handler: ControllerChangeHandler,
        type: ControllerChangeType,
    ) {
        if (parentController !is SettingsMainController) {
            if (type.isEnter && isControllerVisible) {
                setTitle()
            } else if (type.isEnter) {
                view?.alpha = 0f
            }
            setHasOptionsMenu(type.isEnter && isControllerVisible)
        }
        super.onChangeStarted(handler, type)
    }

    override fun onDestroy() {
        viewScope.cancel()
        super.onDestroy()
    }

    inline fun <T> Preference.visibleIf(
        preference: com.fredporciuncula.flow.preferences.Preference<T>,
        crossinline block: (T) -> Boolean,
    ) {
        preference.asImmediateFlowIn(viewScope) { isVisible = block(it) }
    }
}
