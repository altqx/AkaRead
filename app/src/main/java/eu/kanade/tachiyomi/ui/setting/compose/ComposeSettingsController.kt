package eu.kanade.tachiyomi.ui.setting.compose

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.preference.PreferenceScreen
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.bluelinelabs.conductor.ControllerChangeHandler
import com.bluelinelabs.conductor.ControllerChangeType
import com.bluelinelabs.conductor.Router
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.base.SmallToolbarInterface
import eu.kanade.tachiyomi.ui.main.FloatingSearchInterface
import eu.kanade.tachiyomi.ui.main.TabbedInterface
import eu.kanade.tachiyomi.ui.main.compose.mainShellState
import eu.kanade.tachiyomi.ui.main.compose.rememberShellContentPadding
import eu.kanade.tachiyomi.ui.setting.SettingsController
import eu.kanade.tachiyomi.ui.setting.SettingsMainController
import eu.kanade.tachiyomi.ui.setting.titleRes
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import eu.kanade.tachiyomi.util.system.getResourceColor
import eu.kanade.tachiyomi.util.view.activityBinding
import eu.kanade.tachiyomi.util.view.backgroundColor
import eu.kanade.tachiyomi.util.view.isControllerVisible
import java.util.Locale

abstract class ComposeSettingsController : SettingsController() {
    abstract val settingsTitleRes: Int

    private val scrollToKeyState = ScrollToKeyState()

    protected val scrollToKey: String?
        get() = scrollToKeyState.key

    protected fun consumeScrollToKey(key: String?) = scrollToKeyState.consume(key)

    protected val isEmbeddedInPane: Boolean
        get() = parentController is SettingsMainController

    protected val hostRouter: Router
        get() = (parentController as? SettingsMainController)?.router ?: router

    fun requestScrollToKey(key: String?) {
        scrollToKeyState.request(key)
    }

    @Composable
    abstract fun ComposeContent()

    @Composable
    protected fun contentPaddingValues(): PaddingValues =
        if (isEmbeddedInPane) {
            PaddingValues(vertical = 8.dp)
        } else {
            rememberShellContentPadding(
                shellState = mainShellState,
                includeTop = true,
                includeBottom = true,
            )
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup,
        savedInstanceState: Bundle?,
    ): View {
        val hostActivity = activity as? ComponentActivity
        val composeView = ComposeView(hostActivity ?: inflater.context)
        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        if (hostActivity != null) {
            composeView.setViewTreeLifecycleOwner(hostActivity)
            composeView.setViewTreeViewModelStoreOwner(hostActivity)
            composeView.setViewTreeSavedStateRegistryOwner(hostActivity)
        }
        composeView.layoutParams =
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        if (!isEmbeddedInPane) {
            composeView.backgroundColor = composeView.context.getResourceColor(R.attr.background)
            activityBinding?.appBar?.apply {
                lockYPos = false
                y = 0f
                useTabsInPreLayout = (this@ComposeSettingsController as? TabbedInterface)?.showTabs() == true
                setToolbarModeBy(this@ComposeSettingsController)
            }
        }

        composeView.setContent {
            AppComposeTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = if (isEmbeddedInPane) Color.Transparent else MaterialTheme.colorScheme.background,
                ) {
                    CompositionLocalProvider(LocalScrollToKeyState provides scrollToKeyState) {
                        ComposeContent()
                    }
                }
            }
        }
        return composeView
    }

    // PreferenceController.onAttach/onDetach and SettingsController.onViewCreated dereference the RecyclerView/PreferenceManager its onCreateView creates.
    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) = Unit

    // Super would scroll the PreferenceManager RecyclerView this controller never creates.
    override fun onAttach(view: View) {
        preferenceKey?.let { key ->
            scrollToKeyState.request(key)
            preferenceKey = null
        }
    }

    override fun onDetach(view: View) = Unit

    override fun onSaveViewState(
        view: View,
        outState: Bundle,
    ) = Unit

    override fun onRestoreViewState(
        view: View,
        savedViewState: Bundle,
    ) = Unit

    override fun setupPreferenceScreen(screen: PreferenceScreen): PreferenceScreen = screen.apply { titleRes = settingsTitleRes }

    override fun getTitle(): String? = applicationContext?.getString(settingsTitleRes)

    override fun getSearchTitle(): String? =
        if (this is FloatingSearchInterface) {
            searchTitle(getTitle()?.lowercase(Locale.ROOT))
        } else {
            null
        }

    override fun onChangeStarted(
        handler: ControllerChangeHandler,
        type: ControllerChangeType,
    ) {
        super.onChangeStarted(handler, type)
        if (!isEmbeddedInPane && type.isEnter && isControllerVisible) {
            activityBinding?.appBar?.hideBigView(this is SmallToolbarInterface)
            activityBinding?.appBar?.setToolbarModeBy(this)
        }
    }
}
