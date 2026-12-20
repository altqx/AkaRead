package eu.kanade.tachiyomi.ui.webview

import android.annotation.SuppressLint
import android.app.assist.AssistContent
import android.content.res.Configuration
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.graphics.ColorUtils
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat.Type.displayCutout
import androidx.core.view.WindowInsetsCompat.Type.ime
import androidx.core.view.WindowInsetsCompat.Type.systemBars
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.preference.asImmediateFlowIn
import eu.kanade.tachiyomi.ui.base.activity.BaseActivity
import eu.kanade.tachiyomi.ui.security.SecureActivityDelegate
import eu.kanade.tachiyomi.ui.webview.compose.WebViewComposeBinding
import eu.kanade.tachiyomi.ui.webview.compose.WebViewScreen
import eu.kanade.tachiyomi.util.compose.toComposeColorScheme
import eu.kanade.tachiyomi.util.system.getPrefTheme
import eu.kanade.tachiyomi.util.system.getResourceColor
import eu.kanade.tachiyomi.util.system.isInNightMode
import eu.kanade.tachiyomi.util.system.setDefaultSettings
import eu.kanade.tachiyomi.util.view.setStyle

open class BaseWebViewActivity : BaseActivity<WebViewComposeBinding>() {
    private var bundle: Bundle? = null

    protected val webView: WebView
        get() = binding.webView

    protected var pageTitle by mutableStateOf<String?>(null)
    protected var pageUrl by mutableStateOf<String?>(null)
    protected var progressVisible by mutableStateOf(false)
    protected var progressIndeterminate by mutableStateOf(false)
    protected var webProgress by mutableIntStateOf(0)
    protected var swipeRefreshEnabled by mutableStateOf(false)
    protected var swipeRefreshing by mutableStateOf(false)
    protected var canGoBack by mutableStateOf(false)
    protected var canGoForward by mutableStateOf(false)
    protected var showReturnToSource by mutableStateOf(false)
    protected var showOpenInApp by mutableStateOf(false)

    private var themeVersion by mutableIntStateOf(0)
    private var contentStartPaddingPx by mutableIntStateOf(0)
    private var contentEndPaddingPx by mutableIntStateOf(0)
    private var contentBottomPaddingPx by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        delegate.localNightMode = preferences.nightMode().get()
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val webView =
            WebView(this).apply {
                isNestedScrollingEnabled = true
            }
        val swipeRefreshLayout =
            SwipeRefreshLayout(this).apply {
                setStyle()
                isEnabled = false
                setOnRefreshListener {
                    refreshPage()
                }
                addView(
                    webView,
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    ),
                )
            }
        val composeView =
            ComposeView(this).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setViewTreeLifecycleOwner(this@BaseWebViewActivity)
                setViewTreeViewModelStoreOwner(this@BaseWebViewActivity)
                setViewTreeSavedStateRegistryOwner(this@BaseWebViewActivity)
                layoutParams =
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
            }
        binding = WebViewComposeBinding(composeView, webView, swipeRefreshLayout)
        setContentView(composeView)

        ViewCompat.setOnApplyWindowInsetsListener(composeView) { _, insets ->
            val contextView = window?.decorView?.findViewById<View>(R.id.action_mode_bar)
            val barInsets = insets.getInsets(systemBars() or displayCutout())
            contextView?.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                leftMargin = barInsets.left
                rightMargin = barInsets.right
            }
            contentStartPaddingPx = barInsets.left
            contentEndPaddingPx = barInsets.right
            contentBottomPaddingPx = insets.getInsets(systemBars() or ime()).bottom
            val lightBars = !isInNightMode()
            WindowInsetsControllerCompat(window, composeView).apply {
                isAppearanceLightStatusBars = lightBars
                isAppearanceLightNavigationBars = lightBars
            }
            insets
        }

        val initialLightBars = !isInNightMode()
        WindowInsetsControllerCompat(window, composeView).apply {
            isAppearanceLightStatusBars = initialLightBars
            isAppearanceLightNavigationBars = initialLightBars
        }

        window.statusBarColor =
            ColorUtils.setAlphaComponent(
                getResourceColor(R.attr.colorSurface),
                255,
            )

        if (bundle == null) {
            webView.setDefaultSettings()
            webView.webChromeClient =
                object : WebChromeClient() {
                    override fun onProgressChanged(
                        view: WebView?,
                        newProgress: Int,
                    ) {
                        progressVisible = true
                        if (newProgress == 0) {
                            progressIndeterminate = true
                        } else {
                            progressIndeterminate = false
                            webProgress = newProgress
                        }
                        if (newProgress == 100) {
                            progressVisible = false
                            refreshWebViewChrome()
                        }
                        super.onProgressChanged(view, newProgress)
                    }

                    override fun onReceivedTitle(
                        view: WebView?,
                        title: String?,
                    ) {
                        super.onReceivedTitle(view, title)
                        this@BaseWebViewActivity.title = title
                        pageTitle = title
                        pageUrl = webView.url
                    }
                }
        } else {
            bundle?.let {
                webView.restoreState(it)
            }
        }

        composeView.setContent {
            val context = LocalContext.current
            val density = LocalDensity.current
            val colorScheme = remember(context, themeVersion) { context.toComposeColorScheme() }
            MaterialExpressiveTheme(colorScheme = colorScheme) {
                WebViewScreen(
                    title = pageTitle,
                    subtitle = pageUrl,
                    progressVisible = progressVisible,
                    progressIndeterminate = progressIndeterminate,
                    progress = webProgress / 100f,
                    swipeRefreshLayout = swipeRefreshLayout,
                    swipeRefreshEnabled = swipeRefreshEnabled,
                    swipeRefreshing = swipeRefreshing,
                    canGoBack = canGoBack,
                    canGoForward = canGoForward,
                    showReturnToSource = showReturnToSource,
                    showOpenInApp = showOpenInApp,
                    contentStartPadding = with(density) { contentStartPaddingPx.toDp() },
                    contentEndPadding = with(density) { contentEndPaddingPx.toDp() },
                    contentBottomPadding = with(density) { contentBottomPaddingPx.toDp() },
                    onNavigationClick = ::onToolbarNavigationClick,
                    onBackClick = ::onWebBackClick,
                    onForwardClick = ::onWebForwardClick,
                    onReturnToSourceClick = ::onReturnToSourceClick,
                    onOpenInAppClick = ::onOpenInAppClick,
                    onShareClick = ::onShareWebpageClick,
                    onOpenInBrowserClick = ::onOpenInBrowserClick,
                    onClearCookiesClick = ::onClearCookiesClick,
                )
            }
        }

        preferences
            .incognitoMode()
            .asImmediateFlowIn(lifecycleScope) {
                SecureActivityDelegate.setSecure(this)
            }
    }

    protected open fun onToolbarNavigationClick() {
        onBackPressedDispatcher.onBackPressed()
    }

    protected open fun onWebBackClick() {
        webView.goBack()
    }

    protected open fun onWebForwardClick() {
        webView.goForward()
    }

    protected open fun onReturnToSourceClick() = Unit

    protected open fun onOpenInAppClick() = Unit

    protected open fun onShareWebpageClick() = Unit

    protected open fun onOpenInBrowserClick() = Unit

    protected open fun onClearCookiesClick() = Unit

    protected open fun refreshWebViewChrome() = Unit

    override fun onProvideAssistContent(outContent: AssistContent?) {
        super.onProvideAssistContent(outContent)
        webView.url?.let { outContent?.webUri = it.toUri() }
    }

    private fun refreshPage() {
        swipeRefreshing = true
        webView.reload()
    }

    override fun onDestroy() {
        (binding.webView.parent as? ViewGroup)?.removeView(binding.webView)
        binding.webView.destroy()
        super.onDestroy()
    }

    @SuppressLint("ResourceType")
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val lightMode = !isInNightMode()
        val prefTheme = getPrefTheme(preferences)
        setTheme(prefTheme.styleRes)
        if (!lightMode && preferences.themeDarkAmoled().get()) {
            setTheme(R.style.ThemeOverlay_Tachiyomi_Amoled)
        }
        val themeValue = TypedValue()
        theme.resolveAttribute(android.R.attr.windowLightStatusBar, themeValue, true)

        val wic = WindowInsetsControllerCompat(window, window.decorView)
        wic.isAppearanceLightStatusBars = themeValue.data == -1
        wic.isAppearanceLightNavigationBars = themeValue.data == -1

        themeVersion++
        WindowCompat.setDecorFitsSystemWindows(window, false)
    }
}
