package app.akaread.ui.webview

import android.annotation.SuppressLint
import android.app.assist.AssistContent
import android.content.res.Configuration
import android.os.Bundle
import android.os.Message
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.FrameLayout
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
import app.akaread.R
import app.akaread.data.preference.asImmediateFlowIn
import app.akaread.extension.abi.WebViewPackageSpoofGate
import app.akaread.ui.base.activity.BaseActivity
import app.akaread.ui.security.SecureActivityDelegate
import app.akaread.ui.webview.compose.WebViewComposeBinding
import app.akaread.ui.webview.compose.WebViewScreen
import app.akaread.util.compose.toComposeColorScheme
import app.akaread.util.system.WebViewUtil
import app.akaread.util.system.getPrefTheme
import app.akaread.util.system.getResourceColor
import app.akaread.util.system.isInNightMode
import app.akaread.util.system.openInBrowser
import app.akaread.util.system.setDefaultSettings
import app.akaread.util.system.toast
import app.akaread.util.view.setStyle
import timber.log.Timber

open class BaseWebViewActivity : BaseActivity<WebViewComposeBinding>() {
    private var bundle: Bundle? = null
    private lateinit var webViewContainer: FrameLayout
    private var dismissedCloudflareUrl: String? = null

    protected val webView: WebView
        get() = binding.webView

    protected val windowStack: MutableList<WebView> = mutableListOf()
    protected var isRendererGone: Boolean = false

    protected var pageTitle by mutableStateOf<String?>(null)
    protected var pageUrl by mutableStateOf<String?>(null)
    protected var tabCount by mutableIntStateOf(1)
    protected var showCloudflareHelp by mutableStateOf(false)
    protected var progressVisible by mutableStateOf(false)
    protected var progressIndeterminate by mutableStateOf(false)
    protected var webProgress by mutableIntStateOf(0)
    protected var swipeRefreshEnabled by mutableStateOf(false)
    protected var swipeRefreshing by mutableStateOf(false)
    protected var canGoBack by mutableStateOf(false)
    protected var canGoForward by mutableStateOf(false)
    protected var showReturnToSource by mutableStateOf(false)
    protected var showOpenInApp by mutableStateOf(false)
    protected var adBlockEnabled by mutableStateOf(false)
    protected var adBlockPausedForSite by mutableStateOf(false)
    protected var adBlockedCount by mutableIntStateOf(0)
    protected var showCookieInspector by mutableStateOf(false)

    private var themeVersion by mutableIntStateOf(0)
    private var contentStartPaddingPx by mutableIntStateOf(0)
    private var contentEndPaddingPx by mutableIntStateOf(0)
    private var contentBottomPaddingPx by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        delegate.localNightMode = preferences.nightMode().get()
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        if (!WebViewUtil.supportsWebView(this)) {
            toast(R.string.webview_is_required)
            finish()
            return
        }

        val webView =
            try {
                WebViewPackageSpoofGate.withSpoofing { WebView(this) }.apply {
                    isNestedScrollingEnabled = true
                }
            } catch (t: Throwable) {
                if (t is VirtualMachineError) throw t
                Timber.e(t, "Failed to create WebView")
                toast(R.string.webview_is_required)
                finish()
                return
            }
        webViewContainer =
            FrameLayout(this).apply {
                addView(
                    webView,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    ),
                )
            }
        windowStack.add(webView)
        tabCount = windowStack.size
        val swipeRefreshLayout =
            SwipeRefreshLayout(this).apply {
                setStyle()
                isEnabled = false
                setOnRefreshListener {
                    refreshPage()
                }
                setOnChildScrollUpCallback { _, _ ->
                    activeWebViewOrNull()?.canScrollVertically(-1) == true
                }
                addView(
                    webViewContainer,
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
            webView.webChromeClient = createWebChromeClient()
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
                    tabCount = tabCount,
                    showCloudflareHelp = showCloudflareHelp,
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
                    onCloseTabClick = ::onCloseTabClick,
                    onBackClick = ::onWebBackClick,
                    onForwardClick = ::onWebForwardClick,
                    onRefreshClick = ::refreshPage,
                    onReturnToSourceClick = ::onReturnToSourceClick,
                    onOpenInAppClick = ::onOpenInAppClick,
                    onShareClick = ::onShareWebpageClick,
                    onCopyUrlClick = ::onCopyUrlClick,
                    onOpenInBrowserClick = ::onOpenInBrowserClick,
                    onClearCookiesClick = ::onClearCookiesClick,
                    onInspectCookiesClick = ::onInspectCookiesClick,
                    adBlockEnabled = adBlockEnabled,
                    adBlockPausedForSite = adBlockPausedForSite,
                    adBlockedCount = adBlockedCount,
                    onToggleAdBlockSiteClick = ::onToggleAdBlockSiteClick,
                    onCloudflareHelpClick = ::onCloudflareHelpClick,
                    onDismissCloudflareHelpClick = ::onDismissCloudflareHelpClick,
                )
                if (showCookieInspector) {
                    val urls = cookieInspectorUrls()
                    if (urls.isNotEmpty()) {
                        app.akaread.ui.webview.compose.CookieInspectorDialog(
                            title = getString(R.string.net_cookies_title),
                            targetUrls = urls,
                            requiredSourceUrl = cookieInspectorRequiredSourceUrl(),
                            onDismiss = { showCookieInspector = false },
                        )
                    } else {
                        showCookieInspector = false
                    }
                }
            }
        }

        preferences
            .incognitoMode()
            .asImmediateFlowIn(lifecycleScope) {
                SecureActivityDelegate.setSecure(this)
            }
    }

    private fun createWebChromeClient(): WebChromeClient =
        object : WebChromeClient() {
            override fun onProgressChanged(
                view: WebView?,
                newProgress: Int,
            ) {
                if (view === activeWebViewOrNull()) {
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
                }
                super.onProgressChanged(view, newProgress)
            }

            override fun onReceivedTitle(
                view: WebView?,
                title: String?,
            ) {
                super.onReceivedTitle(view, title)
                if (view === activeWebViewOrNull()) {
                    this@BaseWebViewActivity.title = title
                    pageTitle = title
                    pageUrl = view?.url
                }
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?,
            ): Boolean {
                if (!isUserGesture || resultMsg == null) return false
                val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
                val popup = createPopupWebView() ?: return false
                transport.webView = popup
                resultMsg.sendToTarget()
                return true
            }

            override fun onCloseWindow(window: WebView?) {
                if (window == null) return
                closePopupWindow(window)
            }
        }

    private fun createPopupWebView(): WebView? {
        if (isFinishing || isDestroyed || isRendererGone || !WebViewUtil.supportsWebView(this)) return null
        val previous = activeWebViewOrNull()
        val popup =
            try {
                WebViewPackageSpoofGate.withSpoofing { WebView(this) }.apply {
                    isNestedScrollingEnabled = true
                    setDefaultSettings()
                    webChromeClient = createWebChromeClient()
                }
            } catch (t: Throwable) {
                if (t is VirtualMachineError) throw t
                Timber.e(t, "Failed to create popup WebView")
                return null
            }
        configurePopupWebView(popup)
        previous?.visibility = View.INVISIBLE
        webViewContainer.addView(
            popup,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        windowStack.add(popup)
        tabCount = windowStack.size
        popup.requestFocus()
        pageTitle = null
        pageUrl = null
        progressIndeterminate = true
        progressVisible = true
        swipeRefreshing = false
        showCloudflareHelp = false
        refreshWebViewChrome()
        return popup
    }

    protected fun activeWebViewOrNull(): WebView? = windowStack.lastOrNull()

    protected fun hasPopupTabs(): Boolean = windowStack.size > 1

    protected fun closeTopPopup(): Boolean {
        if (windowStack.size <= 1) return false
        return closePopupWindow(windowStack.last())
    }

    protected fun closePopupWindow(window: WebView): Boolean {
        val index = windowStack.indexOf(window)
        if (index <= 0) return false
        val wasTop = index == windowStack.lastIndex
        removeAndDestroyWindow(window)
        tabCount = windowStack.size
        if (wasTop) {
            val next = activeWebViewOrNull()
            next?.visibility = View.VISIBLE
            next?.requestFocus()
            pageTitle = next?.title
            pageUrl = next?.url
            this.title = pageTitle
            progressVisible = false
            swipeRefreshing = false
            refreshWebViewChrome()
            if (next != null) {
                checkCloudflareChallenge(next, next.url)
            } else {
                showCloudflareHelp = false
            }
        } else {
            refreshWebViewChrome()
        }
        return true
    }

    protected fun removeAndDestroyWindow(window: WebView) {
        windowStack.remove(window)
        window.stopLoading()
        (window.parent as? ViewGroup)?.removeView(window)
        window.destroy()
    }

    protected fun onActivePageStarted(url: String?) {
        if (url != dismissedCloudflareUrl) {
            showCloudflareHelp = false
        }
    }

    protected fun checkCloudflareChallenge(
        view: WebView,
        url: String?,
    ) {
        if (isFinishing || isDestroyed || isRendererGone || view !== activeWebViewOrNull()) return
        view.evaluateJavascript(CLOUDFLARE_CHECK_SCRIPT) { result ->
            if (isFinishing || isDestroyed || isRendererGone || view !== activeWebViewOrNull()) return@evaluateJavascript
            val currentUrl = view.url
            if (url != null && currentUrl != null && currentUrl != url) return@evaluateJavascript
            if (result == "true") {
                if (currentUrl == null || currentUrl != dismissedCloudflareUrl) {
                    showCloudflareHelp = true
                }
            } else {
                showCloudflareHelp = false
                dismissedCloudflareUrl = null
            }
        }
    }

    protected open fun configurePopupWebView(webView: WebView) = Unit

    protected open fun onToolbarNavigationClick() {
        onBackPressedDispatcher.onBackPressed()
    }

    protected open fun onCloseTabClick() {
        closeTopPopup()
    }

    protected open fun onWebBackClick() {
        activeWebViewOrNull()?.goBack()
    }

    protected open fun onWebForwardClick() {
        activeWebViewOrNull()?.goForward()
    }

    protected open fun onReturnToSourceClick() = Unit

    protected open fun onOpenInAppClick() = Unit

    protected open fun onShareWebpageClick() = Unit

    protected open fun onCopyUrlClick() = Unit

    protected open fun onOpenInBrowserClick() = Unit

    protected open fun onClearCookiesClick() = Unit

    protected open fun onInspectCookiesClick() {
        showCookieInspector = true
    }

    protected open fun onToggleAdBlockSiteClick() = Unit

    protected open fun cookieInspectorUrls(): List<okhttp3.HttpUrl> = emptyList()

    protected open fun cookieInspectorRequiredSourceUrl(): okhttp3.HttpUrl? = null

    protected open fun onCloudflareHelpClick() {
        openInBrowser(CLOUDFLARE_HELP_URL, forceBrowser = true, fullBrowser = true)
    }

    protected open fun onDismissCloudflareHelpClick() {
        showCloudflareHelp = false
        dismissedCloudflareUrl = activeWebViewOrNull()?.url
    }

    protected open fun refreshWebViewChrome() = Unit

    override fun onProvideAssistContent(outContent: AssistContent?) {
        super.onProvideAssistContent(outContent)
        activeWebViewOrNull()?.url?.let { outContent?.webUri = it.toUri() }
    }

    private fun refreshPage() {
        val current = activeWebViewOrNull() ?: return
        swipeRefreshing = true
        current.reload()
    }

    override fun onDestroy() {
        val windows = windowStack.toList()
        windowStack.clear()
        tabCount = 0
        windows.asReversed().forEach { window ->
            window.stopLoading()
            (window.parent as? ViewGroup)?.removeView(window)
            window.destroy()
        }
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

    companion object {
        private const val CLOUDFLARE_HELP_URL = "https://mihon.app/docs/guides/troubleshooting/#cloudflare"
        private const val CLOUDFLARE_CHECK_SCRIPT =
            "(function(){var html=document.documentElement?document.documentElement.outerHTML:'';" +
                "return html.indexOf('window._cf_chl_opt')!==-1||html.indexOf('Ray ID is')!==-1;})()"
    }
}
