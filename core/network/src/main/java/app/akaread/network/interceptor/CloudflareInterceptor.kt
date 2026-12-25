package app.akaread.network.interceptor

import app.akaread.network.DohConfig
import app.akaread.network.FlareSolverr
import app.akaread.network.FlareSolverrConfig
import eu.kanade.tachiyomi.network.AndroidCookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

class CloudflareInterceptor(
    private val cookieJar: AndroidCookieJar,
    private val userAgentProvider: () -> String,
    private val flareSolverrConfig: () -> FlareSolverrConfig = { FlareSolverrConfig(enabled = false, url = "") },
    private val dohConfig: () -> DohConfig = { DohConfig() },
    private val challengeResolver: ChallengeResolver? = null,
    private val failureMessage: String = DEFAULT_CLOUDFLARE_FAILURE_MESSAGE,
) : Interceptor {
    private val hostLocks = ConcurrentHashMap<String, ReentrantReadWriteLock>()
    private val hostCancels = ConcurrentHashMap<String, Int>()
    private val solver by lazy { FlareSolverr(dohConfig()) }
    private val flareSolverrResolver by lazy {
        FlareSolverrResolver(
            configProvider = flareSolverrConfig,
            solverProvider = { solver },
        )
    }
    private val solverSessions = ConcurrentHashMap<String, SolverSession>()

    private class SolverSession(
        val endpoint: HttpUrl,
        val clearanceValue: String,
        val userAgent: String,
    )

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val host = request.url.host
        val lock = hostLocks.computeIfAbsent(host) { ReentrantReadWriteLock() }
        val cancelsBefore = hostCancels[host] ?: 0
        var allowSolver = true
        while (true) {
            val (response, previousClearance) =
                lock.read {
                    val response = chain.proceed(request.withSolverUserAgent())
                    if (!response.isCloudflareChallenge() || request.body?.isOneShot() == true || request.body?.isDuplex() == true) {
                        return response
                    }
                    response to clearance(request.url)
                }

            val retryWithSolver =
                lock.write {
                    when {
                        isCleared(request.url, previousClearance) -> {
                            response.close()
                            false
                        }
                        (hostCancels[host] ?: 0) != cancelsBefore -> {
                            response.close()
                            throw CloudflareBypassException(failureMessage)
                        }
                        allowSolver && solveExternally(chain, request.url, previousClearance) -> {
                            response.close()
                            true
                        }
                        else -> {
                            response.close()
                            solverSessions.remove(request.url.webViewOrigin())
                            solveWithResolver(chain, request, previousClearance)
                            false
                        }
                    }
                }
            if (!retryWithSolver) return chain.proceed(request.withSolverUserAgent())
            allowSolver = false
        }
    }

    private fun Request.withSolverUserAgent(): Request {
        if (solverSessions.isEmpty()) return this
        val origin = url.webViewOrigin()
        val session = solverSessions[origin] ?: return this
        if (session.endpoint != flareSolverrConfig().endpoint() || session.clearanceValue != clearance(url)) {
            solverSessions.remove(origin, session)
            return this
        }
        return newBuilder().header("User-Agent", session.userAgent).build()
    }

    private fun solveExternally(
        chain: Interceptor.Chain,
        url: HttpUrl,
        previous: String?,
    ): Boolean {
        val endpoint = flareSolverrConfig().endpoint() ?: return false
        if (chain.call().isCanceled()) return false
        val resolution =
            flareSolverrResolver.resolve(
                url = url,
                requestHeaders = chain.request().headers,
                expectedEndpoint = endpoint,
                isCanceled = { chain.call().isCanceled() },
            )
        if (resolution !is ChallengeResolution.Cleared || resolution.cookie == null || resolution.userAgent == null) {
            return false
        }
        if (chain.call().isCanceled()) return false
        if (flareSolverrConfig().endpoint() != endpoint || resolution.cookie.value == previous) return false

        cookieJar.remove(url, listOf(CLEARANCE), 0)
        cookieJar.saveFromResponse(url, listOf(resolution.cookie))
        solverSessions[url.webViewOrigin()] =
            SolverSession(
                endpoint = endpoint,
                clearanceValue = resolution.cookie.value,
                userAgent = resolution.userAgent,
            )
        return true
    }

    private fun solveWithResolver(
        chain: Interceptor.Chain,
        request: Request,
        previousClearance: String?,
    ) {
        val resolver = challengeResolver ?: throw CloudflareBypassException(failureMessage)
        val headers =
            if (request.header("User-Agent").isNullOrBlank()) {
                request.headers.newBuilder().set("User-Agent", userAgentProvider()).build()
            } else {
                request.headers
            }
        val resolution =
            when (resolver) {
                is WebViewChallengeResolver ->
                    resolver.resolve(
                        url = request.challengeUrl(),
                        requestHeaders = headers,
                        previousClearance = previousClearance,
                        isCanceled = { chain.call().isCanceled() },
                    )
                else -> resolver.resolve(request.challengeUrl(), headers)
            }
        when (resolution) {
            is ChallengeResolution.Cleared -> {
                if (resolution.cookie != null) {
                    cookieJar.remove(request.url, listOf(CLEARANCE), 0)
                    cookieJar.saveFromResponse(request.url, listOf(resolution.cookie))
                }
            }
            ChallengeResolution.Interactive -> {
                throw CloudflareBypassException(failureMessage)
            }
            ChallengeResolution.CanceledByUser -> {
                hostCancels.merge(request.url.host, 1, Int::plus)
                throw CloudflareBypassException(failureMessage)
            }
            is ChallengeResolution.Failed -> {
                throw resolution.cause as? CloudflareBypassException
                    ?: CloudflareBypassException(failureMessage, resolution.cause)
            }
        }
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

internal fun Response.isCloudflareChallenge(): Boolean {
    val mitigated = header("cf-mitigated")
    if (mitigated != null) {
        return mitigated.equals("challenge", ignoreCase = true)
    }
    if (code !in CLOUDFLARE_ERROR_CODES) {
        return false
    }
    val server = header("Server")?.lowercase() ?: return false
    return CLOUDFLARE_SERVERS.any { server.contains(it) }
}

internal fun Request.challengeUrl(): HttpUrl = if (method == "GET") url else url.webViewOrigin().toHttpUrl()

internal const val CLEARANCE = "cf_clearance"
internal const val DEFAULT_CLOUDFLARE_FAILURE_MESSAGE =
    "Cloudflare verification failed. Open the site in WebView to verify, then retry."
private val CLOUDFLARE_ERROR_CODES = setOf(403, 503)
private val CLOUDFLARE_SERVERS = setOf("cloudflare", "cloudflare-nginx")
