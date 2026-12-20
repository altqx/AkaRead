package eu.kanade.tachiyomi.ui.webview

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.activity.addCallback
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.source.SourceManager
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.util.system.extensionIntentForText
import eu.kanade.tachiyomi.util.system.openInBrowser
import eu.kanade.tachiyomi.util.system.setUserAgent
import eu.kanade.tachiyomi.util.system.toWebViewHeaders
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.tachiyomi.util.system.webViewOrigin
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import timber.log.Timber
import uy.kohesive.injekt.injectLazy

open class WebViewActivity : BaseWebViewActivity() {
    private val sourceManager by injectLazy<SourceManager>()
    private val network by injectLazy<NetworkHelper>()
    private var bundle: Bundle? = null
    private var originalOrigin: String? = null
    private var lastSourceUrl: String? = null
    private var webViewHeaders = emptyMap<String, String>()

    private var backPressedCallback: OnBackPressedCallback? = null
    private val backCallback = {
        if (webView.canGoBack()) webView.goBack()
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
        val initialTitle = intent.extras?.getString(TITLE_KEY)
        title = initialTitle
        pageTitle = initialTitle

        swipeRefreshEnabled = false

        backPressedCallback = onBackPressedDispatcher.addCallback { backCallback() }
        if (bundle == null) {
            val url = intent.extras!!.getString(URL_KEY) ?: return
            originalOrigin = url.toHttpUrlOrNull()?.webViewOrigin()
            lastSourceUrl = url
            (sourceManager.get(intent.extras!!.getLong(SOURCE_KEY)) as? HttpSource)?.let { source ->
                try {
                    webViewHeaders = source.headers.toWebViewHeaders()
                } catch (e: Exception) {
                    Timber.e(e, "Failed to build headers")
                }
            }

            webView.setUserAgent(webViewHeaders["user-agent"] ?: network.defaultUserAgent)

            webView.webViewClient =
                object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: WebResourceRequest,
                    ): Boolean {
                        if (!request.isForMainFrame) return false
                        if (request.url.scheme == "intent") return true
                        val target = request.url.toString()
                        if (target == view.url || !isSourceOrigin(target)) return false
                        view.loadUrl(target, webViewHeaders)
                        return true
                    }

                    override fun onRenderProcessGone(
                        view: WebView,
                        detail: RenderProcessGoneDetail,
                    ): Boolean {
                        (view.parent as? ViewGroup)?.removeView(view)
                        view.destroy()
                        toast(R.string.webview_crashed)
                        finish()
                        return true
                    }

                    override fun onPageFinished(
                        view: WebView?,
                        url: String?,
                    ) {
                        super.onPageFinished(view, url)
                        pageUrl = url
                        swipeRefreshEnabled = true
                        swipeRefreshing = false
                        refreshWebViewChrome()
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?,
                    ) {
                        super.onReceivedError(view, request, error)
                        if (request?.isForMainFrame == true) {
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
                        if (request?.isForMainFrame == true) {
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
                        updateLastSourceUrl(url)
                        pageUrl = url
                        progressIndeterminate = true
                        progressVisible = true
                        refreshWebViewChrome()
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
                        pageUrl = url
                        if (!isReload) {
                            refreshWebViewChrome()
                        }
                    }
                }

            webView.loadUrl(url, webViewHeaders)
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

    override fun onOpenInBrowserClick() {
        openInBrowser()
    }

    override fun onClearCookiesClick() {
        clearCookies()
    }

    override fun refreshWebViewChrome() {
        canGoBack = webView.canGoBack()
        canGoForward = webView.canGoForward()
        showReturnToSource =
            lastSourceUrl != null &&
            webView.url != null &&
            !isSourceOrigin(webView.url)
        showOpenInApp =
            webView.canGoBack() &&
            (webView.url?.let { extensionIntentForText(it) != null } ?: false)
        webView.url?.let { pageUrl = it }
        reEnableBackPressedCallBack()
    }

    private fun reEnableBackPressedCallBack() {
        backPressedCallback?.isEnabled = webView.canGoBack()
    }

    private fun isSourceOrigin(url: String?): Boolean = originalOrigin != null && url?.toHttpUrlOrNull()?.webViewOrigin() == originalOrigin

    private fun updateLastSourceUrl(url: String?) {
        if (isSourceOrigin(url)) {
            lastSourceUrl = url
        }
    }

    private fun returnToSource() {
        lastSourceUrl?.let { webView.loadUrl(it, webViewHeaders) }
    }

    private fun clearCookies() {
        val url = webView.url ?: return
        try {
            val cleared = network.cookieJar.remove(url.toHttpUrl())
            toast("Cleared $cleared cookies for: $url")
        } catch (e: Exception) {
            Timber.e(e)
            toast("$e")
        }
    }

    private fun openUrlInApp() {
        val url = webView.url ?: return
        extensionIntentForText(url)?.let { startActivity(it) }
    }

    private fun shareWebpage() {
        try {
            val intent =
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, webView.url)
                }
            startActivity(Intent.createChooser(intent, getString(R.string.share)))
        } catch (e: Exception) {
            toast(e.message)
        }
    }

    private fun openInBrowser() {
        webView.url?.let { openInBrowser(it, forceBrowser = true, fullBrowser = true) }
    }
}
