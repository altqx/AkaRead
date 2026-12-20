package app.akaread.network.interceptor

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import okhttp3.Headers
import okhttp3.HttpUrl
import timber.log.Timber

internal fun HttpUrl.webViewOrigin(): String {
    val hostname = if (':' in host) "[$host]" else host
    val portSuffix = if (port == HttpUrl.defaultPort(scheme)) "" else ":$port"
    return "$scheme://$hostname$portSuffix"
}

internal fun Headers.toWebViewHeaders(): Map<String, String> =
    buildMap {
        for ((key, value) in this@toWebViewHeaders) {
            val name = key.lowercase()
            if (name in UNSAFE_HEADER_NAMES || name.startsWith("proxy-")) continue
            if (name == "connection" && value.equals("upgrade", ignoreCase = true)) continue
            putIfAbsent(name, value)
        }
    }

internal fun supportsWebView(context: Context): Boolean {
    try {
        // Throws MissingWebViewPackageException when WebView is unavailable.
        CookieManager.getInstance()
    } catch (e: Throwable) {
        Timber.e(e)
        return false
    }
    return context.packageManager.hasSystemFeature(PackageManager.FEATURE_WEBVIEW)
}

internal fun isWebViewOutdated(): Boolean = (currentWebViewVersion() ?: 0) < MINIMUM_WEBVIEW_VERSION

private fun currentWebViewVersion(): Int? =
    try {
        WebView
            .getCurrentWebViewPackage()
            ?.versionName
            ?.substringBefore('.')
            ?.toIntOrNull()
    } catch (e: Exception) {
        Timber.e(e)
        null
    }

internal fun shouldSkipWebViewWarmup(): Boolean {
    val isMiui = getSystemProperty("ro.miui.ui.version.name")?.isNotEmpty() == true
    val isSamsung = Build.MANUFACTURER.equals("samsung", ignoreCase = true)
    return isMiui || (Build.VERSION.SDK_INT == Build.VERSION_CODES.S && isSamsung)
}

@SuppressLint("PrivateApi")
private fun getSystemProperty(key: String): String? =
    try {
        Class
            .forName("android.os.SystemProperties")
            .getDeclaredMethod("get", String::class.java)
            .invoke(null, key) as String?
    } catch (e: Exception) {
        Timber.w(e, "Unable to use SystemProperties.get")
        null
    }

@SuppressLint("SetJavaScriptEnabled")
internal fun WebView.setDefaultChallengeSettings() {
    with(settings) {
        javaScriptEnabled = true
        domStorageEnabled = true
        useWideViewPort = true
        loadWithOverviewMode = true
        setSupportMultipleWindows(true)
        setSupportZoom(true)
        builtInZoomControls = true
        displayZoomControls = false
        cacheMode = WebSettings.LOAD_DEFAULT
    }
    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
}

internal fun WebView.setChallengeUserAgent(userAgent: String) {
    settings.userAgentString = userAgent
    if (!WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) return

    val versionMatch = CHROME_VERSION_REGEX.find(userAgent) ?: return
    val majorVersion = versionMatch.groupValues[1]
    val fullVersion = majorVersion + versionMatch.groupValues[2].ifEmpty { ".0.0.0" }

    try {
        val metadata = WebSettingsCompat.getUserAgentMetadata(settings)
        // Chrome reduces the UA to "<major>.0.0.0", while client hints keep the full version.
        val hintFullVersion = metadata.fullVersion?.takeIf { it.substringBefore('.') == majorVersion } ?: fullVersion
        val brandVersionList =
            chromeBrandVersions(majorVersion.toInt(), hintFullVersion).map { (brand, major, full) ->
                UserAgentMetadata.BrandVersion
                    .Builder()
                    .setBrand(brand)
                    .setMajorVersion(major)
                    .setFullVersion(full)
                    .build()
            }

        WebSettingsCompat.setUserAgentMetadata(
            settings,
            UserAgentMetadata
                .Builder(metadata)
                .setBrandVersionList(brandVersionList)
                .setFullVersion(hintFullVersion)
                .build(),
        )
    } catch (e: Exception) {
        Timber.e(e, "Failed to set user agent metadata")
    }
}

// Chromium derives client hint brands and their order from the advertised major version.
private fun chromeBrandVersions(
    major: Int,
    fullVersion: String,
): List<Triple<String, String, String>> {
    val greaseVersion = GREASED_VERSIONS[major % GREASED_VERSIONS.size]
    val first = GREASEY_CHARS[major % GREASEY_CHARS.size]
    val second = GREASEY_CHARS[(major + 1) % GREASEY_CHARS.size]
    val grease = "Not${first}A${second}Brand"
    val order = BRAND_ORDERS[major % BRAND_ORDERS.size]
    val brands = arrayOfNulls<Triple<String, String, String>>(3)
    brands[order[0]] = Triple(grease, greaseVersion, "$greaseVersion.0.0.0")
    brands[order[1]] = Triple("Chromium", "$major", fullVersion)
    brands[order[2]] = Triple("Google Chrome", "$major", fullVersion)
    return brands.requireNoNulls().toList()
}

private const val MINIMUM_WEBVIEW_VERSION = 118

// Chromium rejects unsafe request headers and can kill the renderer for a mismatched Origin.
private val UNSAFE_HEADER_NAMES =
    setOf(
        "accept-encoding",
        "content-length",
        "host",
        "trailer",
        "te",
        "upgrade",
        "cookie2",
        "keep-alive",
        "transfer-encoding",
        "set-cookie",
        "origin",
    )
private val GREASEY_CHARS = listOf(" ", "(", ":", "-", ".", "/", ")", ";", "=", "?", "_")
private val GREASED_VERSIONS = listOf("8", "99", "24")
private val BRAND_ORDERS =
    listOf(
        intArrayOf(0, 1, 2),
        intArrayOf(0, 2, 1),
        intArrayOf(1, 0, 2),
        intArrayOf(1, 2, 0),
        intArrayOf(2, 0, 1),
        intArrayOf(2, 1, 0),
    )
private val CHROME_VERSION_REGEX = """Chrome/(\d+)(\.[\d.]+)?""".toRegex()
