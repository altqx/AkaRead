package eu.kanade.tachiyomi.network.interceptor

import android.content.Context
import android.os.Looper
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.webkit.ScriptHandler
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.network.AndroidCookieJar
import eu.kanade.tachiyomi.network.FlareSolverr
import eu.kanade.tachiyomi.util.system.isOutdated
import eu.kanade.tachiyomi.util.system.toWebViewHeaders
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.tachiyomi.util.system.webViewOrigin
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import uy.kohesive.injekt.injectLazy
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write
import kotlin.time.Duration.Companion.seconds

class CloudflareInterceptor(
    private val context: Context,
    private val cookieManager: AndroidCookieJar,
    defaultUserAgentProvider: () -> String,
) : WebViewInterceptor(context, defaultUserAgentProvider) {
    private val preferences: PreferencesHelper by injectLazy()
    private val hostLocks = ConcurrentHashMap<String, ReentrantReadWriteLock>()
    private val solver by lazy { FlareSolverr(preferences.dohProvider()) }
    private val solverSessions = ConcurrentHashMap<String, SolverSession>()

    private class SolverSession(
        val endpoint: HttpUrl,
        val clearance: FlareSolverr.Clearance,
    )

    override fun shouldIntercept(response: Response): Boolean = response.isCloudflareChallenge()

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val lock = hostLocks.computeIfAbsent(request.url.host) { ReentrantReadWriteLock() }
        var allowSolver = true
        while (true) {
            val (response, previousClearance) =
                lock.read {
                    val response = chain.proceed(request.withSolverUserAgent())
                    if (!shouldIntercept(response) || request.body?.isOneShot() == true || request.body?.isDuplex() == true) {
                        return response
                    }
                    response to clearance(request.url)
                }

            val retryWithClearance =
                lock.write {
                    when {
                        isCleared(request.url, previousClearance) -> {
                            response.close()
                            false
                        }
                        allowSolver && solveExternally(chain, request.url, previousClearance) -> {
                            response.close()
                            true
                        }
                        else -> {
                            if (!prepareWebView()) return response
                            solverSessions.remove(request.url.webViewOrigin())
                            solve(chain, request, response, previousClearance)
                            false
                        }
                    }
                }
            if (!retryWithClearance) return chain.proceed(request.withSolverUserAgent())
            allowSolver = false
        }
    }

    private fun configuredEndpoint(): HttpUrl? =
        if (preferences.useFlareSolverr()) FlareSolverr.endpoint(preferences.flareSolverrUrl()) else null

    private fun Request.withSolverUserAgent(): Request {
        if (solverSessions.isEmpty()) return this
        val origin = url.webViewOrigin()
        val session = solverSessions[origin] ?: return this
        if (session.endpoint != configuredEndpoint() || session.clearance.cookie.value != clearance(url)) {
            solverSessions.remove(origin, session)
            return this
        }
        return newBuilder().header("User-Agent", session.clearance.userAgent).build()
    }

    private fun solveExternally(
        chain: Interceptor.Chain,
        url: HttpUrl,
        previous: String?,
    ): Boolean {
        val endpoint = configuredEndpoint() ?: return false
        if (chain.call().isCanceled()) return false
        val solution = solver.solve(endpoint, url) ?: return false
        if (chain.call().isCanceled()) return false
        if (configuredEndpoint() != endpoint || solution.cookie.value == previous) return false

        cookieManager.remove(url, listOf(CLEARANCE), 0)
        cookieManager.saveFromResponse(url, listOf(solution.cookie))
        solverSessions[url.webViewOrigin()] = SolverSession(endpoint, solution)
        return true
    }

    override fun intercept(
        chain: Interceptor.Chain,
        request: Request,
        response: Response,
    ): Response {
        solve(chain, request, response, clearance(request.url))
        return chain.proceed(request)
    }

    private fun clearance(url: HttpUrl): String? = cookieManager.get(url).firstOrNull { it.name == CLEARANCE }?.value

    private fun isCleared(
        url: HttpUrl,
        previous: String?,
    ): Boolean {
        val value = clearance(url)
        return !value.isNullOrBlank() && value != previous
    }

    private fun solve(
        chain: Interceptor.Chain,
        request: Request,
        response: Response,
        previousClearance: String?,
    ) {
        response.close()
        val failure = context.getString(R.string.failed_to_bypass_cloudflare)
        if (Looper.myLooper() == Looper.getMainLooper()) throw IOException(failure)

        val solved =
            try {
                runBlocking(Dispatchers.Main) {
                    withTimeoutOrNull(30.seconds) {
                        verify(chain, request, previousClearance)
                    }
                }
            } catch (e: IOException) {
                throw e
            } catch (e: Exception) {
                throw IOException(failure, e)
            }
        if (solved != true) {
            cookieManager.remove(request.url, listOf(CLEARANCE), 0)
            throw IOException(failure)
        }
    }

    private suspend fun verify(
        chain: Interceptor.Chain,
        request: Request,
        previousClearance: String?,
    ): Boolean {
        repeat(5) {
            if (chain.call().isCanceled()) throw IOException("Canceled")
            cookieManager.remove(request.url, listOf(CLEARANCE), 0)
            val challenge = CloudflareChallenge(request) { isCleared(request.url, previousClearance) }
            when (challenge.run(createWebView(request))) {
                Outcome.CLEARED -> return true
                Outcome.INTERACTIVE -> return false
                Outcome.FAILED -> if (!preferences.forceBypassCloudflare()) return false
            }
        }
        return false
    }
}

internal fun Response.isCloudflareChallenge(): Boolean =
    header("cf-mitigated").equals("challenge", ignoreCase = true) &&
        header("Server")?.lowercase() in CLOUDFLARE_SERVERS

internal fun Request.challengeUrl(): HttpUrl = if (method == "GET") url else url.webViewOrigin().toHttpUrl()

private enum class Outcome { CLEARED, INTERACTIVE, FAILED }

private class CloudflareChallenge(
    private val request: Request,
    private val isCleared: () -> Boolean,
) : WebViewClient() {
    private val url = request.challengeUrl().toString()
    private val result = CompletableDeferred<Outcome>()
    private var challengeFound = false
    private var rendererGone = false
    private var script: ScriptHandler? = null
    private var removeListener: (() -> Unit)? = null

    suspend fun run(view: WebView): Outcome {
        try {
            view.webViewClient = this
            listenForChallengeEvents(view)
            view.loadUrl(url, request.headers.toWebViewHeaders())
            return result.await()
        } finally {
            if (!rendererGone) {
                if (!isCleared() && view.isOutdated()) {
                    view.context.toast(R.string.please_update_webview, Toast.LENGTH_LONG)
                }
                removeListener?.invoke()
                script?.remove()
                view.stopLoading()
            }
            view.destroy()
        }
    }

    private fun listenForChallengeEvents(view: WebView) {
        val origins = setOf(request.url.webViewOrigin())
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
        if (isCleared()) {
            result.complete(Outcome.CLEARED)
        } else if (url == this.url) {
            if (!challengeFound) {
                result.complete(Outcome.FAILED)
            } else if (script == null && removeListener != null) {
                view.evaluateJavascript(LISTENER_SCRIPT, null)
            }
        }
    }

    override fun onReceivedHttpError(
        view: WebView,
        request: WebResourceRequest,
        error: WebResourceResponse,
    ) {
        if (!request.isForMainFrame) return
        challengeFound =
            error.responseHeaders.orEmpty().any { (name, value) ->
                name.equals("cf-mitigated", ignoreCase = true) && value.equals("challenge", ignoreCase = true)
            }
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

private val CLOUDFLARE_SERVERS = setOf("cloudflare", "cloudflare-nginx")
private const val CLEARANCE = "cf_clearance"
private const val BRIDGE = "akaReadChallenge"
private const val LISTENER_SCRIPT = """
    addEventListener("message", ({data}) => {
        if (data?.source === "cloudflare-challenge") {
            window.$BRIDGE?.postMessage(data.event);
        }
    })
"""
