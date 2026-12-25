package app.akaread.network

import android.content.Context
import app.akaread.extension.abi.NetworkDelegate
import app.akaread.network.dns.CustomHostsTable
import app.akaread.network.interceptor.CloudflareChallengeQueue
import app.akaread.network.interceptor.CloudflareInterceptor
import app.akaread.network.interceptor.DEFAULT_CLOUDFLARE_FAILURE_MESSAGE
import app.akaread.network.interceptor.SourceRateLimitBackoffInterceptor
import app.akaread.network.interceptor.UncaughtExceptionInterceptor
import app.akaread.network.interceptor.UserAgentInterceptor
import app.akaread.network.interceptor.WebViewChallengeException
import app.akaread.network.interceptor.WebViewChallengeResolver
import app.akaread.network.proxy.LocalProxyRelay
import app.akaread.network.proxy.ProxyRoutingInterceptor
import app.akaread.network.proxy.ProxyRuleResolver
import eu.kanade.tachiyomi.network.AndroidCookieJar
import okhttp3.Cache
import okhttp3.CompressionInterceptor
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.DnsCache
import okhttp3.Gzip
import okhttp3.OkHttpClient
import okhttp3.brotli.Brotli
import okhttp3.logging.HttpLoggingInterceptor
import okhttp3.zstd.Zstd
import timber.log.Timber
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class NetworkConfig(
    val verboseLogging: () -> Boolean = { false },
    val redactSensitiveHeaders: () -> Boolean = { true },
    val dohConfig: () -> DohConfig = { DohConfig() },
    val customHostsProvider: () -> CustomHostsTable = { CustomHostsTable.EMPTY },
    val sourceUrlOverrideRegistry: SourceUrlOverrideRegistry = SourceUrlOverrideRegistry(),
    val proxyRuleResolver: ProxyRuleResolver = ProxyRuleResolver(),
    val localProxyRelay: LocalProxyRelay = LocalProxyRelay(routeResolver = proxyRuleResolver::resolveForHost, customHostsProvider = customHostsProvider),
    val defaultUserAgent: () -> String,
    val flareSolverrConfig: () -> FlareSolverrConfig = { FlareSolverrConfig(enabled = false, url = "") },
    val forceBypassCloudflare: () -> Boolean = { false },
    val challengeQueue: CloudflareChallengeQueue? = null,
    val isNightMode: () -> Boolean = { false },
    val cloudflareFailureMessage: String = DEFAULT_CLOUDFLARE_FAILURE_MESSAGE,
    val onChallengeWarning: ((WebViewChallengeException) -> Unit)? = null,
)

class NetworkClientFactory(
    private val context: Context,
    private val config: NetworkConfig,
) : NetworkDelegate {
    override val cookieJar = AndroidCookieJar()

    val rateLimitBackoffInterceptor = SourceRateLimitBackoffInterceptor()

    private val dnsCache = DnsCache()

    override val client: OkHttpClient by lazy {
        val webViewResolver =
            WebViewChallengeResolver(
                context = context,
                cookieJar = cookieJar,
                userAgentProvider = ::defaultUserAgent,
                forceBypassProvider = config.forceBypassCloudflare,
                challengeQueue = config.challengeQueue,
                isNightModeProvider = config.isNightMode,
                onProxyHttpAuth = config.localProxyRelay::handleWebViewHttpAuth,
                onError = config.onChallengeWarning,
                failureMessage = config.cloudflareFailureMessage,
            )
        val dispatcher =
            Dispatcher().apply {
                maxRequests = 64
                maxRequestsPerHost = 12
            }
        val connectTimeoutMillis = 30.seconds.inWholeMilliseconds
        val readTimeoutMillis = 30.seconds.inWholeMilliseconds
        val writeTimeoutMillis = 10.seconds.inWholeMilliseconds
        val callTimeoutMillis = 2.minutes.inWholeMilliseconds
        OkHttpClient
            .Builder()
            .cookieJar(cookieJar)
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
            .connectTimeout(connectTimeoutMillis, TimeUnit.MILLISECONDS)
            .readTimeout(readTimeoutMillis, TimeUnit.MILLISECONDS)
            .writeTimeout(writeTimeoutMillis, TimeUnit.MILLISECONDS)
            .callTimeout(callTimeoutMillis, TimeUnit.MILLISECONDS)
            .cache(Cache(File(context.cacheDir, "network_cache"), 25L * 1024 * 1024))
            .addInterceptor(UncaughtExceptionInterceptor())
            .addInterceptor(BaseUrlRewriteInterceptor(config.sourceUrlOverrideRegistry))
            .addInterceptor(UserAgentInterceptor(::defaultUserAgent))
            .addInterceptor(ProxyRoutingInterceptor(config.proxyRuleResolver, config.localProxyRelay))
            .addInterceptor(rateLimitBackoffInterceptor)
            .addInterceptor(CompressionInterceptor(Gzip, Brotli, Zstd))
            .apply {
                if (config.verboseLogging()) {
                    addNetworkInterceptor(
                        createHttpLoggingInterceptor(config.redactSensitiveHeaders()),
                    )
                }
            }.withDoh(
                config = config.dohConfig(),
                customHostsProvider = config.customHostsProvider,
                dnsCache = dnsCache,
                connectTimeoutMillis = connectTimeoutMillis,
                readTimeoutMillis = readTimeoutMillis,
                writeTimeoutMillis = writeTimeoutMillis,
                callTimeoutMillis = callTimeoutMillis,
            ).addInterceptor(
                CloudflareInterceptor(
                    cookieJar = cookieJar,
                    userAgentProvider = ::defaultUserAgent,
                    flareSolverrConfig = config.flareSolverrConfig,
                    dohConfig = config.dohConfig,
                    challengeResolver = webViewResolver,
                    failureMessage = config.cloudflareFailureMessage,
                ),
            ).build()
    }

    override val defaultUserAgent: String
        get() = config.defaultUserAgent().replace("\n", " ").trim()
}

private val SENSITIVE_HEADERS =
    listOf(
        "Authorization",
        "Auth",
        "Cookie",
        "Set-Cookie",
        "Proxy-Authorization",
        "Proxy-Authenticate",
    )

internal fun createHttpLoggingInterceptor(
    redactSensitiveHeaders: Boolean,
    logger: HttpLoggingInterceptor.Logger = HttpLoggingInterceptor.Logger { Timber.tag("OkHttp").v(it) },
): HttpLoggingInterceptor =
    HttpLoggingInterceptor(logger).apply {
        level = HttpLoggingInterceptor.Level.HEADERS
        if (redactSensitiveHeaders) {
            SENSITIVE_HEADERS.forEach(::redactHeader)
        }
    }
