package app.akaread.ui.webview

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Bundle
import android.webkit.HttpAuthHandler
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.activity.addCallback
import androidx.lifecycle.lifecycleScope
import app.akaread.R
import app.akaread.di.fromAppGraph
import app.akaread.network.adblock.AdBlockDecision
import app.akaread.network.cookie.CookieStoreManager
import app.akaread.source.LocalSource
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.launch
import app.akaread.util.system.clipboardManager
import app.akaread.util.system.extensionIntentForText
import app.akaread.util.system.openInBrowser
import app.akaread.util.system.setUserAgent
import app.akaread.util.system.toWebViewHeaders
import app.akaread.util.system.toast
import app.akaread.util.system.webViewOrigin
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import timber.log.Timber
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

open class WebViewActivity : BaseWebViewActivity() {
    private val sourceManager by fromAppGraph { it.sourceManager }
    private val network by fromAppGraph { it.networkHelper }
    private val networkPreferences by fromAppGraph { it.networkPreferences }
    private val sourceUrlOverrideRegistry by fromAppGraph { it.sourceUrlOverrideRegistry }
    private val localProxyRelay by fromAppGraph { it.localProxyRelay }
    private val webViewProxyBridge by fromAppGraph { it.webViewProxyBridge }
    private val webViewAdBlockEngine by fromAppGraph { it.webViewAdBlockEngine }
    private var bundle: Bundle? = null
    private var originalOrigin: String? = null
    private var lastSourceUrl: String? = null
    private var activeSourceId: Long = -1L
    private var webViewHeaders = emptyMap<String, String>()
    private val currentPageHttpUrl = AtomicReference<HttpUrl?>(null)
    private val blockedRequestsCounter = AtomicInteger(0)

    private var backPressedCallback: OnBackPressedCallback? = null
    private val backCallback = {
        val current = activeWebViewOrNull()
        when {
            current?.canGoBack() == true -> current.goBack()
            closeTopPopup() -> Unit
        }
        reEnableBackPressedCallBack()
    }

    companion object {
        const val SOURCE_KEY = "source_key"
        const val URL_KEY = "url_key"
        const val TITLE_KEY = "title_key"

        fun newIntent(
            context: Context,
            url: String,
            sourceId: Long? = null,
            title: String? = null,
        ): Intent {
            val intent = Intent(context, WebViewActivity::class.java)
            intent.putExtra(SOURCE_KEY, sourceId)
            intent.putExtra(URL_KEY, url)
            intent.putExtra(TITLE_KEY, title)
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            return intent
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (isFinishing || activeWebViewOrNull() == null) return
        val initialTitle = intent.extras?.getString(TITLE_KEY)
        title = initialTitle
        pageTitle = initialTitle

        swipeRefreshEnabled = false

        backPressedCallback = onBackPressedDispatcher.addCallback(enabled = false) { backCallback() }
        adBlockEnabled = networkPreferences.webViewAdBlockEnabled().get()
        webViewProxyBridge.syncWithConfig()
        if (bundle == null) {
            val extras = intent.extras ?: return
            val rawUrl = extras.getString(URL_KEY) ?: return
            val sourceId = extras.getLong(SOURCE_KEY, -1L)
            activeSourceId = sourceId
            val url =
                if (sourceId != -1L) {
                    sourceUrlOverrideRegistry.effectiveHomeUrl(sourceId, rawUrl)
                } else {
                    rawUrl
                }
            originalOrigin = url.toHttpUrlOrNull()?.webViewOrigin()
            lastSourceUrl = url
            currentPageHttpUrl.set(url.toHttpUrlOrNull())
            updateAdBlockSiteState(url)
            if (sourceId != -1L && sourceId != LocalSource.ID && !sourceManager.isLoaded && sourceManager.get(sourceId) == null) {
                progressIndeterminate = true
                progressVisible = true
                lifecycleScope.launch {
                    sourceManager.awaitLoaded()
                    if (!isRendererGone && !isFinishing && !isDestroyed) {
                        loadInitialUrl(url, sourceId)
                    }
                }
            } else {
                loadInitialUrl(url, sourceId)
            }
        }
    }

    private fun loadInitialUrl(
        url: String,
        sourceId: Long,
    ) {
        if (sourceId != -1L) {
            (sourceManager.get(sourceId) as? HttpSource)?.let { source ->
                try {
                    webViewHeaders = source.headers.toWebViewHeaders()
                } catch (t: Throwable) {
                    if (t is VirtualMachineError) throw t
                    Timber.e(t, "Failed to build headers")
                }
            }
        }

        webView.setUserAgent(webViewHeaders["user-agent"] ?: network.defaultUserAgent)
        webView.webViewClient = createWebViewClient()
        webView.loadUrl(url, webViewHeaders)
    }

    override fun configurePopupWebView(webView: WebView) {
        webView.setUserAgent(webViewHeaders["user-agent"] ?: network.defaultUserAgent)
        webView.webViewClient = createWebViewClient()
    }

    private fun createWebViewClient(): WebViewClient =
        object : WebViewClient() {
            private val proxyAuthAttempts = AtomicInteger(0)

            override fun onReceivedHttpAuthRequest(
                view: WebView,
                handler: HttpAuthHandler,
                host: String?,
                realm: String?,
            ) {
                if (localProxyRelay.handleWebViewHttpAuth(handler, host, realm, proxyAuthAttempts)) {
                    return
                }
                super.onReceivedHttpAuthRequest(view, handler, host, realm)
            }

            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest,
            ): WebResourceResponse? {
                val requestUrl = request.url?.toString()?.toHttpUrlOrNull() ?: return null
                val decision =
                    webViewAdBlockEngine.evaluate(
                        requestUrl = requestUrl,
                        pageUrl = currentPageHttpUrl.get(),
                        isMainFrame = request.isForMainFrame,
                    )
                if (decision == AdBlockDecision.BLOCK) {
                    val count = blockedRequestsCounter.incrementAndGet()
                    runOnUiThread { adBlockedCount = count }
                    return WebResourceResponse(
                        "text/plain",
                        "utf-8",
                        200,
                        "OK",
                        emptyMap(),
                        ByteArrayInputStream(ByteArray(0)),
                    )
                }
                return null
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest,
            ): Boolean {
                if (!request.isForMainFrame) return false
                if (request.url.scheme.equals("intent", ignoreCase = true)) return true
                val targetUrl = request.url?.toString()?.toHttpUrlOrNull()
                if (targetUrl != null && webViewAdBlockEngine.shouldBlockPopupNavigation(targetUrl, currentPageHttpUrl.get())) {
                    val count = blockedRequestsCounter.incrementAndGet()
                    adBlockedCount = count
                    return true
                }
                if (request.isRedirect || !request.method.equals("GET", ignoreCase = true)) return false
                if (!hasCustomWebViewHeaders()) return false
                val target = request.url.toString()
                if (target == view.url || !isSourceOrigin(target)) return false
                view.loadUrl(target, webViewHeaders)
                return true
            }

            override fun onRenderProcessGone(
                view: WebView,
                detail: RenderProcessGoneDetail,
            ): Boolean {
                isRendererGone = true
                removeAndDestroyWindow(view)
                toast(R.string.webview_crashed)
                finish()
                return true
            }

            override fun onPageFinished(
                view: WebView?,
                url: String?,
            ) {
                super.onPageFinished(view, url)
                if (view === activeWebViewOrNull()) {
                    pageUrl = url
                    swipeRefreshEnabled = true
                    swipeRefreshing = false
                    refreshWebViewChrome()
                    if (view != null) {
                        checkCloudflareChallenge(view, url)
                    }
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?,
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true && view === activeWebViewOrNull()) {
                    swipeRefreshing = false
                    progressVisible = false
                }
            }

            override fun onReceivedHttpError(
                view: WebView?,
                request: WebResourceRequest?,
                errorResponse: WebResourceResponse?,
            ) {
                super.onReceivedHttpError(view, request, errorResponse)
                if (request?.isForMainFrame == true && view === activeWebViewOrNull()) {
                    swipeRefreshing = false
                    progressVisible = false
                }
            }

            override fun onPageStarted(
                view: WebView?,
                url: String?,
                favicon: Bitmap?,
            ) {
                super.onPageStarted(view, url, favicon)
                proxyAuthAttempts.set(0)
                updateLastSourceUrl(url)
                if (view === activeWebViewOrNull()) {
                    currentPageHttpUrl.set(url?.toHttpUrlOrNull())
                    blockedRequestsCounter.set(0)
                    adBlockedCount = 0
                    updateAdBlockSiteState(url)
                    onActivePageStarted(url)
                    pageUrl = url
                    progressIndeterminate = true
                    progressVisible = true
                    refreshWebViewChrome()
                }
            }

            override fun onPageCommitVisible(
                view: WebView?,
                url: String?,
            ) {
                super.onPageCommitVisible(view, url)
                view?.scrollTo(0, 0)
            }

            override fun doUpdateVisitedHistory(
                view: WebView?,
                url: String?,
                isReload: Boolean,
            ) {
                super.doUpdateVisitedHistory(view, url, isReload)
                updateLastSourceUrl(url)
                if (view === activeWebViewOrNull()) {
                    currentPageHttpUrl.set(url?.toHttpUrlOrNull())
                    updateAdBlockSiteState(url)
                    pageUrl = url
                    if (!isReload) {
                        refreshWebViewChrome()
                    }
                }
            }
        }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refreshWebViewChrome()
    }

    override fun onToolbarNavigationClick() {
        backPressedCallback?.isEnabled = false
        onBackPressedDispatcher.onBackPressed()
    }

    override fun onReturnToSourceClick() {
        returnToSource()
    }

    override fun onOpenInAppClick() {
        openUrlInApp()
    }

    override fun onShareWebpageClick() {
        shareWebpage()
    }

    override fun onCopyUrlClick() {
        copyUrl()
    }

    override fun onOpenInBrowserClick() {
        openInBrowser()
    }

    override fun onClearCookiesClick() {
        clearCookies()
    }

    override fun onToggleAdBlockSiteClick() {
        val currentUrl = (activeWebViewOrNull()?.url ?: pageUrl)?.toHttpUrlOrNull() ?: return
        val siteKey = (currentUrl.topPrivateDomain() ?: currentUrl.host).lowercase(Locale.ROOT)
        val pausedPref = networkPreferences.webViewAdBlockPausedHosts()
        val updated = pausedPref.get().toMutableSet()
        if (siteKey in updated) {
            updated.remove(siteKey)
        } else {
            updated.add(siteKey)
        }
        pausedPref.set(updated)
        updateAdBlockSiteState(currentUrl.toString())
        activeWebViewOrNull()?.reload()
    }

    override fun cookieInspectorUrls(): List<HttpUrl> {
        val currentUrl = (activeWebViewOrNull()?.url ?: pageUrl).orEmpty()
        val source = if (activeSourceId != -1L) sourceManager.get(activeSourceId) as? HttpSource else null
        return if (source != null) {
            CookieStoreManager.candidateUrlsForSource(
                baseUrl = source.baseUrl,
                homeUrl = runCatching { source.getHomeUrl() }.getOrNull(),
                effectiveUrl = currentUrl.ifBlank { sourceUrlOverrideRegistry.overrideForSource(source.id) },
            )
        } else {
            CookieStoreManager.candidateUrlsForSource(baseUrl = currentUrl)
        }
    }

    override fun cookieInspectorRequiredSourceUrl(): HttpUrl? {
        val current = (activeWebViewOrNull()?.url ?: pageUrl)?.toHttpUrlOrNull()
        if (current != null) return current
        val source = if (activeSourceId != -1L) sourceManager.get(activeSourceId) as? HttpSource else null
        return source?.baseUrl?.toHttpUrlOrNull()
    }

    private fun updateAdBlockSiteState(url: String?) {
        val parsed = url?.toHttpUrlOrNull()
        val paused = networkPreferences.webViewAdBlockPausedHosts().get()
        adBlockPausedForSite =
            if (parsed == null) {
                false
            } else {
                val host = parsed.host.lowercase(Locale.ROOT)
                val top = parsed.topPrivateDomain()?.lowercase(Locale.ROOT)
                host in paused || (top != null && top in paused)
            }
    }

    override fun refreshWebViewChrome() {
        val current = activeWebViewOrNull()
        val currentUrl = current?.url
        canGoBack = current?.canGoBack() == true
        canGoForward = current?.canGoForward() == true
        showReturnToSource =
            lastSourceUrl != null &&
            currentUrl != null &&
            !isSourceOrigin(currentUrl)
        showOpenInApp =
            canGoBack &&
            (currentUrl?.let { extensionIntentForText(it) != null } ?: false)
        currentUrl?.let { pageUrl = it }
        reEnableBackPressedCallBack()
    }

    private fun reEnableBackPressedCallBack() {
        backPressedCallback?.isEnabled = (activeWebViewOrNull()?.canGoBack() == true) || hasPopupTabs()
    }

    private fun hasCustomWebViewHeaders(): Boolean = webViewHeaders.keys.any { !it.equals("user-agent", ignoreCase = true) }

    private fun isSourceOrigin(url: String?): Boolean = originalOrigin != null && url?.toHttpUrlOrNull()?.webViewOrigin() == originalOrigin

    private fun updateLastSourceUrl(url: String?) {
        if (isSourceOrigin(url)) {
            lastSourceUrl = url
        }
    }

    private fun returnToSource() {
        lastSourceUrl?.let { activeWebViewOrNull()?.loadUrl(it, webViewHeaders) }
    }

    private fun clearCookies() {
        val url = activeWebViewOrNull()?.url ?: return
        try {
            val cleared = network.cookieJar.remove(url.toHttpUrl())
            toast("Cleared $cleared cookies for: $url")
        } catch (e: Exception) {
            Timber.e(e)
            toast("$e")
        }
    }

    private fun openUrlInApp() {
        val url = activeWebViewOrNull()?.url ?: return
        extensionIntentForText(url)?.let { startActivity(it) }
    }

    private fun shareWebpage() {
        val url = activeWebViewOrNull()?.url ?: return
        try {
            val intent =
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, url)
                }
            startActivity(Intent.createChooser(intent, getString(R.string.share)))
        } catch (e: Exception) {
            toast(e.message)
        }
    }

    private fun copyUrl() {
        val url = activeWebViewOrNull()?.url ?: return
        clipboardManager.setPrimaryClip(ClipData.newPlainText(url, url))
        toast(getString(R.string._copied_to_clipboard, getString(R.string.webview_url_label)))
    }

    private fun openInBrowser() {
        activeWebViewOrNull()?.url?.let { openInBrowser(it, forceBrowser = true, fullBrowser = true) }
    }
}
