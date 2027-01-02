package app.akaread.network.interceptor

import android.content.Context
import android.graphics.Rect
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.ViewGroup
import android.webkit.HttpAuthHandler
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.ScriptHandler
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import app.akaread.extension.abi.WebViewPackageSpoofGate
import eu.kanade.tachiyomi.network.AndroidCookieJar
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class WebViewChallengeResolver(
    private val context: Context,
    private val cookieJar: AndroidCookieJar,
    private val userAgentProvider: () -> String,
    private val forceBypassProvider: () -> Boolean = { false },
    private val challengeQueue: CloudflareChallengeQueue? = null,
    private val isNightModeProvider: () -> Boolean = { false },
    private val onProxyHttpAuth: ((HttpAuthHandler, String?, String?, AtomicInteger) -> Boolean)? = null,
    private val onError: ((WebViewChallengeException) -> Unit)? = null,
    private val isCanceled: () -> Boolean = { false },
    private val failureMessage: String = DEFAULT_CLOUDFLARE_FAILURE_MESSAGE,
) : ChallengeResolver {
    private val initWebView by lazy {
        // https://bugs.chromium.org/p/chromium/issues/detail?id=1279562
        if (shouldSkipWebViewWarmup()) return@lazy
        try {
            WebViewPackageSpoofGate.withSpoofing { WebSettings.getDefaultUserAgent(context) }
        } catch (_: Exception) {
        }
    }

    override fun resolve(
        url: HttpUrl,
        requestHeaders: Headers,
    ): ChallengeResolution =
        resolve(
            url = url,
            requestHeaders = requestHeaders,
            previousClearance = clearance(url),
            isCanceled = isCanceled,
        )

    internal fun resolve(
        url: HttpUrl,
        requestHeaders: Headers,
        previousClearance: String?,
        isCanceled: () -> Boolean,
    ): ChallengeResolution {
        if (!supportsWebView(context)) {
            val error =
                WebViewChallengeException(
                    message = WEBVIEW_REQUIRED_MESSAGE,
                    code = WebViewChallengeException.Code.WEBVIEW_REQUIRED,
                )
            onError?.invoke(error)
            return ChallengeResolution.Failed(error)
        }
        initWebView
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return ChallengeResolution.Failed(CloudflareBypassException(failureMessage))
        }

        val outcome =
            try {
                runBlocking(Dispatchers.Main) {
                    verify(url, requestHeaders, previousClearance, isCanceled)
                }
            } catch (e: IOException) {
                return ChallengeResolution.Failed(e)
            } catch (e: Exception) {
                return ChallengeResolution.Failed(CloudflareBypassException(failureMessage, e))
            }

        return when (outcome) {
            Outcome.CLEARED -> ChallengeResolution.Cleared()
            Outcome.INTERACTIVE -> ChallengeResolution.Interactive
            Outcome.CANCELED_BY_USER -> ChallengeResolution.CanceledByUser
            Outcome.FAILED -> ChallengeResolution.Failed(CloudflareBypassException(failureMessage))
        }
    }

    private suspend fun verify(
        url: HttpUrl,
        requestHeaders: Headers,
        previousClearance: String?,
        isCanceled: () -> Boolean,
    ): Outcome {
        repeat(5) {
            if (isCanceled()) throw IOException("Canceled")
            if (isCleared(url, previousClearance)) return Outcome.CLEARED
            if (previousClearance != null && clearance(url) == previousClearance) {
                cookieJar.remove(url, listOf(CLEARANCE), 0)
            }
            val view =
                WebViewPackageSpoofGate.withSpoofing { WebView(themedContext()) }.apply {
                    setDefaultChallengeSettings()
                    // Empty User-Agent causes Chromium WebView to revert to the system default.
                    setChallengeUserAgent(requestHeaders["User-Agent"]?.takeIf { it.isNotBlank() } ?: userAgentProvider())
                }
            val challenge =
                CloudflareChallenge(
                    url = url,
                    requestHeaders = requestHeaders,
                    challengeQueue = challengeQueue,
                    isCleared = { candidate -> isCleared(candidate, previousClearance) },
                    isCanceled = isCanceled,
                    onProxyHttpAuth = onProxyHttpAuth,
                    onOutdatedWebView = {
                        onError?.invoke(
                            WebViewChallengeException(
                                message = WEBVIEW_OUTDATED_MESSAGE,
                                code = WebViewChallengeException.Code.WEBVIEW_OUTDATED,
                            ),
                        )
                    },
                )
            when (val attempt = challenge.run(view)) {
                Outcome.CLEARED -> return Outcome.CLEARED
                Outcome.INTERACTIVE -> return Outcome.INTERACTIVE
                Outcome.CANCELED_BY_USER -> return Outcome.CANCELED_BY_USER
                Outcome.FAILED -> if (!forceBypassProvider()) return Outcome.FAILED
            }
        }
        return Outcome.FAILED
    }

    // Application context is always light-themed; match app night mode so Turnstile renders in dark mode.
    private fun themedContext(): Context {
        val theme =
            if (isNightModeProvider()) {
                android.R.style.Theme_DeviceDefault
            } else {
                android.R.style.Theme_DeviceDefault_Light
            }
        return ContextThemeWrapper(context, theme)
    }

    private fun clearance(url: HttpUrl): String? = cookieJar.get(url).firstOrNull { it.name == CLEARANCE }?.value

    private fun isCleared(
        url: HttpUrl,
        previous: String?,
    ): Boolean {
        val value = clearance(url)
        return !value.isNullOrBlank() && value != previous
    }
}

private enum class Outcome { CLEARED, INTERACTIVE, CANCELED_BY_USER, FAILED }

private class CloudflareChallenge(
    private val url: HttpUrl,
    private val requestHeaders: Headers,
    private val challengeQueue: CloudflareChallengeQueue?,
    private val isCleared: (HttpUrl) -> Boolean,
    private val isCanceled: () -> Boolean,
    private val onProxyHttpAuth: ((HttpAuthHandler, String?, String?, AtomicInteger) -> Boolean)?,
    private val onOutdatedWebView: () -> Unit,
) : WebViewClient() {
    private val targetUrl = url.toString()
    private val result = CompletableDeferred<Outcome>()
    private val interactiveEntered = CompletableDeferred<Unit>()
    private val proxyAuthAttempts = AtomicInteger(0)
    private var activeChallenge: InteractiveCloudflareChallenge? = null
    private var challengeFound = false
    private var rendererGone = false
    private var script: ScriptHandler? = null
    private var removeListener: (() -> Unit)? = null

    suspend fun run(view: WebView): Outcome {
        val cancelWatcher =
            kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch {
                while (!result.isCompleted) {
                    if (isCanceled()) {
                        result.complete(Outcome.FAILED)
                        return@launch
                    }
                    delay(250.milliseconds)
                }
            }
        try {
            view.webViewClient = this
            listenForChallengeEvents(view)
            view.loadUrl(targetUrl, requestHeaders.toWebViewHeaders())

            val initialOutcome =
                withTimeoutOrNull(30.seconds) {
                    kotlinx.coroutines.selects.select<Outcome?> {
                        result.onAwait { it }
                        interactiveEntered.onAwait { null }
                    }
                }
            if (initialOutcome != null) {
                return initialOutcome
            }
            if (result.isCompleted) {
                return result.await()
            }
            if (interactiveEntered.isCompleted) {
                return withTimeoutOrNull(3.minutes) { result.await() } ?: Outcome.FAILED
            }
            return Outcome.FAILED
        } finally {
            cancelWatcher.cancel()
            activeChallenge?.let { queued ->
                challengeQueue?.remove(queued)
                activeChallenge = null
            }
            if (!rendererGone) {
                if (!isCleared(url) && isWebViewOutdated()) {
                    onOutdatedWebView()
                }
                removeListener?.invoke()
                script?.remove()
                view.stopLoading()
            }
            (view.parent as? ViewGroup)?.removeView(view)
            view.destroy()
        }
    }

    private fun listenForChallengeEvents(view: WebView) {
        val origins = setOf(url.webViewOrigin())
        val listener =
            WebViewCompat.WebMessageListener { _, message, _, isMainFrame, _ ->
                if (isMainFrame && message.type == WebMessageCompat.TYPE_STRING) {
                    handleBridgeMessage(view, message.data.orEmpty())
                }
            }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.JS_INJECTION_IN_FRAME_AND_WORLD)) {
            val world = WebViewCompat.getExecutionWorld(view, BRIDGE)
            WebViewCompat.addWebMessageListener(view, BRIDGE, origins, world, listener)
            removeListener = { WebViewCompat.removeWebMessageListener(view, world, BRIDGE) }
            // Querying Turnstile DOM from the page's own world fails verification; inject WIDGET_SCRIPT only in an isolated world.
            script =
                WebViewCompat.addJavaScriptOnEvent(
                    view,
                    "$LISTENER_SCRIPT\n$WIDGET_SCRIPT",
                    WebViewCompat.INJECTION_EVENT_DOCUMENT_START,
                    origins,
                    world,
                )
        } else if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(view, BRIDGE, origins, listener)
            removeListener = { WebViewCompat.removeWebMessageListener(view, BRIDGE) }
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                script = WebViewCompat.addDocumentStartJavaScript(view, LISTENER_SCRIPT, origins)
            }
        }
    }

    private fun handleBridgeMessage(
        view: WebView,
        event: String,
    ) {
        when {
            event == "interactiveBegin" -> {
                if (activeChallenge != null) return
                val queue = challengeQueue
                if (queue == null) {
                    result.complete(Outcome.INTERACTIVE)
                    return
                }
                val interactive =
                    InteractiveCloudflareChallenge(
                        id = queue.nextChallengeId(),
                        host = url.host,
                        url = targetUrl,
                        webView = view,
                        onCancel = { result.complete(Outcome.CANCELED_BY_USER) },
                    )
                if (queue.enqueue(interactive)) {
                    activeChallenge = interactive
                    interactiveEntered.complete(Unit)
                } else {
                    result.complete(Outcome.INTERACTIVE)
                }
            }
            event == "fail" -> result.complete(Outcome.FAILED)
            event.startsWith(WIDGET_PREFIX) -> {
                val edges = event.removePrefix(WIDGET_PREFIX).split(',').mapNotNull { it.toIntOrNull() }
                if (edges.size == 4 && edges[2] > edges[0] && edges[3] > edges[1]) {
                    activeChallenge?.widgetRect?.value = Rect(edges[0], edges[1], edges[2], edges[3])
                }
            }
        }
    }

    override fun onReceivedHttpAuthRequest(
        view: WebView,
        handler: HttpAuthHandler,
        host: String?,
        realm: String?,
    ) {
        if (onProxyHttpAuth?.invoke(handler, host, realm, proxyAuthAttempts) == true) {
            return
        }
        super.onReceivedHttpAuthRequest(view, handler, host, realm)
    }

    override fun onPageFinished(
        view: WebView,
        url: String,
    ) {
        if (result.isCompleted) return
        if (hasClearance(url)) {
            result.complete(Outcome.CLEARED)
            return
        }
        if (url == targetUrl && script == null && removeListener != null) {
            view.evaluateJavascript(LISTENER_SCRIPT, null)
        }
        if (!challengeFound && activeChallenge == null && url.isNotBlank() && url != "about:blank") {
            view.evaluateJavascript(CHALLENGE_PRESENT_SCRIPT) { value ->
                if (result.isCompleted || rendererGone) return@evaluateJavascript
                when {
                    value == "true" -> challengeFound = true
                    hasClearance(url) -> result.complete(Outcome.CLEARED)
                    else -> result.complete(Outcome.FAILED)
                }
            }
        }
    }

    private fun hasClearance(loadedUrl: String): Boolean {
        if (isCleared(this.url)) return true
        val parsed = loadedUrl.toHttpUrlOrNull() ?: return false
        return isSameSite(parsed) && isCleared(parsed)
    }

    private fun isSameSite(loadedUrl: HttpUrl): Boolean {
        if (loadedUrl.host.equals(url.host, ignoreCase = true)) return true
        val targetDomain = url.topPrivateDomain()
        val loadedDomain = loadedUrl.topPrivateDomain()
        return targetDomain != null && targetDomain.equals(loadedDomain, ignoreCase = true)
    }

    override fun onReceivedHttpError(
        view: WebView,
        request: WebResourceRequest,
        error: WebResourceResponse,
    ) {
        if (!request.isForMainFrame) return
        val headers = error.responseHeaders.orEmpty()
        val hasMitigatedChallenge =
            headers.any { (name, value) ->
                name.equals("cf-mitigated", ignoreCase = true) && value.equals("challenge", ignoreCase = true)
            }
        val isCloudflareError =
            error.statusCode in CLOUDFLARE_ERROR_CODES &&
                headers.any { (name, value) ->
                    name.equals("server", ignoreCase = true) && value.contains("cloudflare", ignoreCase = true)
                }
        challengeFound = hasMitigatedChallenge || isCloudflareError
        if (!challengeFound && activeChallenge == null) result.complete(Outcome.FAILED)
    }

    override fun onReceivedError(
        view: WebView,
        request: WebResourceRequest,
        error: WebResourceError,
    ) {
        if (request.isForMainFrame) result.complete(Outcome.FAILED)
    }

    override fun onRenderProcessGone(
        view: WebView,
        detail: RenderProcessGoneDetail,
    ): Boolean {
        rendererGone = true
        result.complete(Outcome.FAILED)
        return true
    }
}

internal const val WEBVIEW_REQUIRED_MESSAGE = "WebView is required for AkaRead"
internal const val WEBVIEW_OUTDATED_MESSAGE = "Please update the WebView app for better compatibility"
private val CLOUDFLARE_ERROR_CODES = setOf(403, 503)
private const val BRIDGE = "akaReadChallenge"
private const val WIDGET_PREFIX = "widget:"
private const val LISTENER_SCRIPT = """
    addEventListener("message", ({data}) => {
        if (data?.source === "cloudflare-challenge") {
            window.$BRIDGE?.postMessage(data.event);
        }
    });
"""
private const val WIDGET_SCRIPT = """
    addEventListener("message", ({data}) => {
        if (data?.source !== "cloudflare-challenge" || data.event !== "interactiveBegin") return;
        const timer = setInterval(() => {
            const widget = document.querySelector("input[name=cf-turnstile-response]")?.parentElement;
            if (!widget) return;
            widget.scrollIntoView({block: "center"});
            const {left, top, width, height} = widget.getBoundingClientRect();
            const dpr = window.devicePixelRatio || 1;
            const rect = [left, top, left + Math.min(width, 300), top + height].map(edge => Math.round(edge * dpr));
            window.$BRIDGE?.postMessage("$WIDGET_PREFIX" + rect.join(","));
        }, 200);
        addEventListener("pagehide", () => clearInterval(timer), {once: true});
    });
"""
private const val CHALLENGE_PRESENT_SCRIPT =
    """(function(){return !!(window._cf_chl_opt||document.querySelector('script[src*="challenge-platform"],script[src*="challenges.cloudflare.com"],iframe[src*="challenges.cloudflare.com"],#challenge-running,#challenge-form,#turnstile-wrapper'));})()"""
