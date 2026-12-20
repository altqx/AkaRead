package app.akaread.util.system

import android.content.Context
import android.webkit.WebView
import app.akaread.network.interceptor.MINIMUM_WEBVIEW_VERSION as NETWORK_MINIMUM_WEBVIEW_VERSION
import app.akaread.network.interceptor.chromeBrandVersions as networkChromeBrandVersions
import app.akaread.network.interceptor.currentWebViewVersion as networkCurrentWebViewVersion
import app.akaread.network.interceptor.isWebViewOutdated
import app.akaread.network.interceptor.setDefaultWebViewSettings
import app.akaread.network.interceptor.setWebViewUserAgent
import app.akaread.network.interceptor.supportsWebView as networkSupportsWebView
import app.akaread.network.interceptor.toWebViewHeaders as networkToWebViewHeaders
import app.akaread.network.interceptor.webViewOrigin as networkWebViewOrigin
import okhttp3.Headers
import okhttp3.HttpUrl

object WebViewUtil {
    const val MINIMUM_WEBVIEW_VERSION = NETWORK_MINIMUM_WEBVIEW_VERSION
    private const val FALLBACK_USER_AGENT_CHROME_VERSION = 134

    private const val CHROME_PACKAGE = "com.android.chrome"
    private const val YOUTUBE_FOR_TV_PACKAGE = "com.google.android.youtube.tv"
    private const val SYSTEM_SETTINGS_PACKAGE = "com.android.settings"

    fun getDefaultUserAgent(): String {
        val chromeVersion = currentWebViewVersion()?.takeIf { it > 0 } ?: FALLBACK_USER_AGENT_CHROME_VERSION
        return "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/$chromeVersion.0.0.0 Mobile Safari/537.36"
    }

    internal fun currentWebViewVersion(): Int? = networkCurrentWebViewVersion()

    fun supportsWebView(context: Context): Boolean = networkSupportsWebView(context)

    @Volatile
    private var cachedSpoofedPackageName: String? = null

    fun spoofedPackageName(context: Context): String {
        cachedSpoofedPackageName?.let { return it }
        return synchronized(this) {
            cachedSpoofedPackageName?.let { return@synchronized it }
            resolveSpoofedPackageName(context).also { cachedSpoofedPackageName = it }
        }
    }

    private fun resolveSpoofedPackageName(context: Context): String =
        runCatching { context.packageManager.getPackageInfo(CHROME_PACKAGE, 0) }
            .recoverCatching { context.packageManager.getPackageInfo(SYSTEM_SETTINGS_PACKAGE, 0) }
            .recoverCatching { context.packageManager.getPackageInfo(YOUTUBE_FOR_TV_PACKAGE, 0) }
            .fold(
                onSuccess = { it.packageName },
                onFailure = {
                    @Suppress("DEPRECATION")
                    context.packageManager
                        .getInstalledPackages(0)
                        .randomOrNull()
                        ?.packageName
                        ?: CHROME_PACKAGE
                },
            )
}

fun WebView.isOutdated(): Boolean = isWebViewOutdated()

fun WebView.setDefaultSettings() = setDefaultWebViewSettings()

fun WebView.setUserAgent(userAgent: String) = setWebViewUserAgent(userAgent)

internal fun HttpUrl.webViewOrigin(): String = networkWebViewOrigin()

fun Headers.toWebViewHeaders(): Map<String, String> = networkToWebViewHeaders()

internal fun chromeBrandVersions(
    major: Int,
    fullVersion: String,
): List<Triple<String, String, String>> = networkChromeBrandVersions(major, fullVersion)
