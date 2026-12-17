package eu.kanade.tachiyomi.ui.webview

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.activity.addCallback
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.source.SourceManager
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.util.system.extensionIntentForText
import eu.kanade.tachiyomi.util.system.getResourceColor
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
        if (binding.webview.canGoBack()) binding.webview.goBack()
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
        title = intent.extras?.getString(TITLE_KEY)

        binding.swipeRefresh.isEnabled = false

        backPressedCallback = onBackPressedDispatcher.addCallback { backCallback() }
        binding.toolbar.setNavigationOnClickListener {
            backPressedCallback?.isEnabled = false
            onBackPressedDispatcher.onBackPressed()
        }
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

            binding.webview.setUserAgent(webViewHeaders["user-agent"] ?: network.defaultUserAgent)

            binding.webview.webViewClient =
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
                        invalidateOptionsMenu()
                        binding.swipeRefresh.isEnabled = true
                        binding.swipeRefresh.isRefreshing = false
                    }

                    override fun onPageStarted(
                        view: WebView?,
                        url: String?,
                        favicon: Bitmap?,
                    ) {
                        super.onPageStarted(view, url, favicon)
                        updateLastSourceUrl(url)
                        binding.progressBar.isIndeterminate = true
                        binding.progressBar.isVisible = true
                        invalidateOptionsMenu()
                    }

                    override fun onPageCommitVisible(
                        view: WebView?,
                        url: String?,
                    ) {
                        super.onPageCommitVisible(view, url)
                        binding.webview.scrollTo(0, 0)
                    }

                    override fun doUpdateVisitedHistory(
                        view: WebView?,
                        url: String?,
                        isReload: Boolean,
                    ) {
                        super.doUpdateVisitedHistory(view, url, isReload)
                        updateLastSourceUrl(url)
                        if (!isReload) {
                            invalidateOptionsMenu()
                        }
                    }
                }

            binding.webview.loadUrl(url, webViewHeaders)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        invalidateOptionsMenu()
    }

    /**
     * Called when the options menu of the toolbar is being created. It adds our custom menu.
     */
    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.webview, menu)
        return true
    }

    private fun reEnableBackPressedCallBack() {
        backPressedCallback?.isEnabled = binding.webview.canGoBack()
    }

    private fun isSourceOrigin(url: String?): Boolean = originalOrigin != null && url?.toHttpUrlOrNull()?.webViewOrigin() == originalOrigin

    private fun updateLastSourceUrl(url: String?) {
        if (isSourceOrigin(url)) {
            lastSourceUrl = url
        }
    }

    private fun returnToSource() {
        lastSourceUrl?.let { binding.webview.loadUrl(it, webViewHeaders) }
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        val backItem = binding.toolbar.menu.findItem(R.id.action_web_back)
        val forwardItem = binding.toolbar.menu.findItem(R.id.action_web_forward)
        val returnToSourceItem = binding.toolbar.menu.findItem(R.id.action_return_to_source)
        backItem?.isEnabled = binding.webview.canGoBack()
        forwardItem?.isEnabled = binding.webview.canGoForward()
        val hasHistory = binding.webview.canGoBack() || binding.webview.canGoForward()
        backItem?.isVisible = hasHistory
        forwardItem?.isVisible = hasHistory
        returnToSourceItem?.isVisible =
            lastSourceUrl != null &&
            binding.webview.url != null &&
            !isSourceOrigin(binding.webview.url)
        val tintColor = getResourceColor(R.attr.actionBarTintColor)
        val translucentWhite = ColorUtils.setAlphaComponent(tintColor, 127)
        backItem.icon?.setTint(if (binding.webview.canGoBack()) tintColor else translucentWhite)
        forwardItem?.icon?.setTint(if (binding.webview.canGoForward()) tintColor else translucentWhite)
        val extensionCanOpenUrl =
            binding.webview.canGoBack() &&
                binding.webview.url?.let { extensionIntentForText(it) != null } ?: false
        binding.toolbar.menu
            .findItem(R.id.action_open_in_app)
            ?.isVisible = extensionCanOpenUrl
        reEnableBackPressedCallBack()
        return super.onPrepareOptionsMenu(menu)
    }

    /**
     * Called when an item of the options menu was clicked. Used to handle clicks on our menu
     * entries.
     */
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_web_back -> binding.webview.goBack()
            R.id.action_return_to_source -> returnToSource()
            R.id.action_web_forward -> binding.webview.goForward()
            R.id.action_web_share -> shareWebpage()
            R.id.action_web_browser -> openInBrowser()
            R.id.action_open_in_app -> openUrlInApp()
            R.id.action_web_clear_cookies -> clearCookies()
        }
        return super.onOptionsItemSelected(item)
    }

    private fun clearCookies() {
        val url = binding.webview.url ?: return
        try {
            val cleared = network.cookieJar.remove(url.toHttpUrl())
            toast("Cleared $cleared cookies for: $url")
        } catch (e: Exception) {
            Timber.e(e)
            toast("$e")
        }
    }

    private fun openUrlInApp() {
        val url = binding.webview.url ?: return
        extensionIntentForText(url)?.let { startActivity(it) }
    }

    private fun shareWebpage() {
        try {
            val intent =
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, binding.webview.url)
                }
            startActivity(Intent.createChooser(intent, getString(R.string.share)))
        } catch (e: Exception) {
            toast(e.message)
        }
    }

    private fun openInBrowser() {
        binding.webview.url?.let { openInBrowser(it, forceBrowser = true, fullBrowser = true) }
    }
}
