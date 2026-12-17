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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.preference.PreferenceScreen
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.bluelinelabs.conductor.ControllerChangeHandler
import com.bluelinelabs.conductor.ControllerChangeType
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.base.SmallToolbarInterface
import eu.kanade.tachiyomi.ui.main.FloatingSearchInterface
import eu.kanade.tachiyomi.ui.main.TabbedInterface
import eu.kanade.tachiyomi.ui.setting.SettingsController
import eu.kanade.tachiyomi.ui.setting.titleRes
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import eu.kanade.tachiyomi.util.system.getResourceColor
import eu.kanade.tachiyomi.util.view.activityBinding
import eu.kanade.tachiyomi.util.view.backgroundColor
import eu.kanade.tachiyomi.util.view.fullAppBarHeight
import eu.kanade.tachiyomi.util.view.isControllerVisible
import eu.kanade.tachiyomi.util.view.requestApplyInsetsWhenAttached
import java.util.Locale

abstract class ComposeSettingsController : SettingsController() {
    abstract val settingsTitleRes: Int

    private var topPaddingPx by mutableIntStateOf(0)
    private var bottomPaddingPx by mutableIntStateOf(0)

    private val scrollToKeyState = ScrollToKeyState()

    protected val scrollToKey: String?
        get() = scrollToKeyState.key

    protected fun consumeScrollToKey(key: String?) = scrollToKeyState.consume(key)

    @Composable
    abstract fun ComposeContent()

    @Composable
    protected fun contentPaddingValues(): PaddingValues {
        val density = LocalDensity.current
        return PaddingValues(
            top = with(density) { topPaddingPx.toDp() },
            bottom = with(density) { bottomPaddingPx.toDp() },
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
        composeView.backgroundColor = composeView.context.getResourceColor(R.attr.background)

        ViewCompat.setOnApplyWindowInsetsListener(composeView) { _, insets ->
            val systemInsets = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topPaddingPx = systemInsets.top + (fullAppBarHeight ?: 0)
            bottomPaddingPx = systemInsets.bottom
            insets
        }
        composeView.requestApplyInsetsWhenAttached()
        activityBinding?.appBar?.doOnLayout { composeView.requestApplyInsets() }

        activityBinding?.appBar?.apply {
            lockYPos = false
            y = 0f
            useTabsInPreLayout = (this@ComposeSettingsController as? TabbedInterface)?.showTabs() == true
            setToolbarModeBy(this@ComposeSettingsController)
        }

        composeView.setContent {
            AppComposeTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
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
        if (type.isEnter && isControllerVisible) {
            activityBinding?.appBar?.hideBigView(this is SmallToolbarInterface)
            activityBinding?.appBar?.setToolbarModeBy(this)
        }
    }
}
