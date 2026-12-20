package app.akaread.network.interceptor

import android.content.Context
import android.os.Looper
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
import eu.kanade.tachiyomi.network.AndroidCookieJar
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import kotlin.time.Duration.Companion.seconds

class WebViewChallengeResolver(
    private val context: Context,
    private val cookieJar: AndroidCookieJar,
    private val userAgentProvider: () -> String,
    private val forceBypassProvider: () -> Boolean = { false },
    private val onError: ((WebViewChallengeException) -> Unit)? = null,
    private val isCanceled: () -> Boolean = { false },
    private val failureMessage: String = DEFAULT_CLOUDFLARE_FAILURE_MESSAGE,
) : ChallengeResolver {
    private val initWebView by lazy {
        // https://bugs.chromium.org/p/chromium/issues/detail?id=1279562
        if (shouldSkipWebViewWarmup()) return@lazy
        try {
            WebSettings.getDefaultUserAgent(context)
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
                    withTimeoutOrNull(30.seconds) {
                        verify(url, requestHeaders, previousClearance, isCanceled)
                    }
                }
            } catch (e: IOException) {
                return ChallengeResolution.Failed(e)
            } catch (e: Exception) {
                return ChallengeResolution.Failed(CloudflareBypassException(failureMessage, e))
            }

        return when (outcome) {
            Outcome.CLEARED -> ChallengeResolution.Cleared()
            Outcome.INTERACTIVE -> ChallengeResolution.Interactive
            Outcome.FAILED, null -> ChallengeResolution.Failed(CloudflareBypassException(failureMessage))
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
                WebView(context).apply {
                    setDefaultChallengeSettings()
                    // Empty User-Agent causes Chromium WebView to revert to the system default.
                    setChallengeUserAgent(requestHeaders["User-Agent"]?.takeIf { it.isNotBlank() } ?: userAgentProvider())
                }
            val challenge =
                CloudflareChallenge(
                    url = url,
                    requestHeaders = requestHeaders,
                    isCleared = { candidate -> isCleared(candidate, previousClearance) },
                    onOutdatedWebView = {
                        onError?.invoke(
                            WebViewChallengeException(
                                message = WEBVIEW_OUTDATED_MESSAGE,
                                code = WebViewChallengeException.Code.WEBVIEW_OUTDATED,
                            ),
                        )
                    },
                )
            when (challenge.run(view)) {
                Outcome.CLEARED -> return Outcome.CLEARED
                Outcome.INTERACTIVE -> return Outcome.INTERACTIVE
                Outcome.FAILED -> if (!forceBypassProvider()) return Outcome.FAILED
            }
        }
        return Outcome.FAILED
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

private enum class Outcome { CLEARED, INTERACTIVE, FAILED }

private class CloudflareChallenge(
    private val url: HttpUrl,
    private val requestHeaders: Headers,
    private val isCleared: (HttpUrl) -> Boolean,
    private val onOutdatedWebView: () -> Unit,
) : WebViewClient() {
    private val targetUrl = url.toString()
    private val result = CompletableDeferred<Outcome>()
    private var challengeFound = false
    private var rendererGone = false
    private var script: ScriptHandler? = null
    private var removeListener: (() -> Unit)? = null

    suspend fun run(view: WebView): Outcome {
        try {
            view.webViewClient = this
            listenForChallengeEvents(view)
            view.loadUrl(targetUrl, requestHeaders.toWebViewHeaders())
            return result.await()
        } finally {
            if (!rendererGone) {
                if (!isCleared(url) && isWebViewOutdated()) {
                    onOutdatedWebView()
                }
                removeListener?.invoke()
                script?.remove()
                view.stopLoading()
            }
            view.destroy()
        }
    }

    private fun listenForChallengeEvents(view: WebView) {
        val origins = setOf(url.webViewOrigin())
        val listener =
            WebViewCompat.WebMessageListener { _, message, _, isMainFrame, _ ->
                if (isMainFrame && message.type == WebMessageCompat.TYPE_STRING) {
                    when (message.data) {
                        "interactiveBegin" -> result.complete(Outcome.INTERACTIVE)
                        "fail" -> result.complete(Outcome.FAILED)
                    }
                }
            }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.JS_INJECTION_IN_FRAME_AND_WORLD)) {
            val world = WebViewCompat.getExecutionWorld(view, BRIDGE)
            WebViewCompat.addWebMessageListener(view, BRIDGE, origins, world, listener)
            removeListener = { WebViewCompat.removeWebMessageListener(view, world, BRIDGE) }
            script =
                WebViewCompat.addJavaScriptOnEvent(
                    view,
                    LISTENER_SCRIPT,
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
        if (!challengeFound && url.isNotBlank() && url != "about:blank") {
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
        if (!challengeFound) result.complete(Outcome.FAILED)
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
private const val LISTENER_SCRIPT = """
    addEventListener("message", ({data}) => {
        if (data?.source === "cloudflare-challenge") {
            window.$BRIDGE?.postMessage(data.event);
        }
    })
"""
private const val CHALLENGE_PRESENT_SCRIPT =
    """(function(){return !!(window._cf_chl_opt||document.querySelector('script[src*="challenge-platform"],script[src*="challenges.cloudflare.com"],iframe[src*="challenges.cloudflare.com"],#challenge-running,#challenge-form,#turnstile-wrapper'));})()"""
