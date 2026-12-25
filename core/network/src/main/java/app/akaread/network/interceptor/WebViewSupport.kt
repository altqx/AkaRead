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
import app.akaread.extension.abi.WebViewPackageSpoofGate
import okhttp3.Headers
import okhttp3.HttpUrl
import timber.log.Timber

const val MINIMUM_WEBVIEW_VERSION = 118

// Chromium rejects unsafe request headers and can kill the renderer for a mismatched Origin.
val UNSAFE_HEADER_NAMES: Set<String> =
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

data class ClientHintsBrand(
    val brand: String,
    val majorVersion: String,
    val fullVersion: String,
)

data class ClientHintsMetadata(
    val brands: List<ClientHintsBrand>,
    val fullVersion: String?,
    val mobile: Boolean,
    val platform: String?,
) {
    val secChUa: String
        get() = brands.joinToString(", ") { "\"${it.brand}\";v=\"${it.majorVersion}\"" }

    val secChUaFullVersionList: String
        get() = brands.joinToString(", ") { "\"${it.brand}\";v=\"${it.fullVersion}\"" }

    val secChUaMobile: String
        get() = if (mobile) "?1" else "?0"

    val secChUaPlatform: String?
        get() = platform?.takeIf { it.isNotBlank() }?.let { "\"$it\"" }

    fun toHeaders(): Map<String, String> =
        buildMap {
            put("Sec-CH-UA", secChUa)
            put("Sec-CH-UA-Mobile", secChUaMobile)
            secChUaPlatform?.let { put("Sec-CH-UA-Platform", it) }
            put("Sec-CH-UA-Full-Version-List", secChUaFullVersionList)
            fullVersion?.let { put("Sec-CH-UA-Full-Version", "\"$it\"") }
        }
}

fun HttpUrl.webViewOrigin(): String {
    val hostname = if (':' in host) "[$host]" else host
    val portSuffix = if (port == HttpUrl.defaultPort(scheme)) "" else ":$port"
    return "$scheme://$hostname$portSuffix"
}

fun Headers.toWebViewHeaders(): Map<String, String> =
    buildMap {
        for ((key, value) in this@toWebViewHeaders) {
            val name = key.lowercase()
            if (name in UNSAFE_HEADER_NAMES || name.startsWith("proxy-")) continue
            if (name == "connection" && value.equals("upgrade", ignoreCase = true)) continue
            putIfAbsent(name, value)
        }
    }

fun supportsWebView(context: Context): Boolean {
    try {
        // Throws MissingWebViewPackageException when WebView is unavailable.
        WebViewPackageSpoofGate.withSpoofing { CookieManager.getInstance() }
    } catch (e: Throwable) {
        Timber.e(e)
        return false
    }
    return context.packageManager.hasSystemFeature(PackageManager.FEATURE_WEBVIEW)
}

fun isWebViewOutdated(): Boolean = (currentWebViewVersion() ?: 0) < MINIMUM_WEBVIEW_VERSION

fun currentWebViewVersion(): Int? =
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
fun WebView.setDefaultWebViewSettings() {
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
    WebViewPackageSpoofGate.withSpoofing {
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
    }
}

internal fun WebView.setDefaultChallengeSettings() = setDefaultWebViewSettings()

fun WebView.setWebViewUserAgent(userAgent: String) {
    settings.userAgentString = userAgent
    if (!WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) return

    try {
        val metadata = WebSettingsCompat.getUserAgentMetadata(settings)
        val hints =
            resolveClientHintsMetadata(
                userAgent = userAgent,
                existingFullVersion = metadata.fullVersion,
                defaultPlatform = metadata.platform,
                defaultMobile = metadata.isMobile,
            )
        val brandVersionList =
            hints.brands.map { brand ->
                UserAgentMetadata.BrandVersion
                    .Builder()
                    .setBrand(brand.brand)
                    .setMajorVersion(brand.majorVersion)
                    .setFullVersion(brand.fullVersion)
                    .build()
            }

        val builder =
            UserAgentMetadata
                .Builder(metadata)
                .setBrandVersionList(brandVersionList)
                .setFullVersion(hints.fullVersion)
                .setMobile(hints.mobile)
        hints.platform?.takeIf { it.isNotBlank() }?.let { platform ->
            builder.setPlatform(platform)
            if (!platform.equals(metadata.platform, ignoreCase = true)) {
                builder.setPlatformVersion("")
                builder.setModel("")
            }
        }
        WebSettingsCompat.setUserAgentMetadata(settings, builder.build())
    } catch (e: Exception) {
        Timber.e(e, "Failed to set user agent metadata")
    }
}

internal fun WebView.setChallengeUserAgent(userAgent: String) = setWebViewUserAgent(userAgent)

fun resolveClientHintsMetadata(
    userAgent: String,
    existingFullVersion: String? = null,
    defaultPlatform: String? = null,
    defaultMobile: Boolean = true,
): ClientHintsMetadata {
    val platform = inferPlatform(userAgent) ?: defaultPlatform
    val mobile = inferMobile(userAgent, defaultMobile)
    val versionMatch = CHROME_VERSION_REGEX.find(userAgent)
    val majorInt = versionMatch?.groupValues?.get(1)?.toIntOrNull()
    if (versionMatch == null || majorInt == null) {
        // Non-Chrome UAs emit a GREASE-only brand list so WebView does not leak default Chromium brands.
        return ClientHintsMetadata(
            brands = listOf(NON_CHROME_GREASE_BRAND),
            fullVersion = null,
            mobile = mobile,
            platform = platform,
        )
    }

    val majorVersion = versionMatch.groupValues[1]
    val fullVersion = majorVersion + versionMatch.groupValues[2].ifEmpty { ".0.0.0" }
    // Chrome reduces the UA to "<major>.0.0.0", while client hints keep the full version.
    val hintFullVersion = existingFullVersion?.takeIf { it.substringBefore('.') == majorVersion } ?: fullVersion
    val brands =
        chromeBrandVersions(majorInt, hintFullVersion).map { (brand, major, full) ->
            ClientHintsBrand(brand = brand, majorVersion = major, fullVersion = full)
        }
    return ClientHintsMetadata(
        brands = brands,
        fullVersion = hintFullVersion,
        mobile = mobile,
        platform = platform,
    )
}

// Chromium derives client hint brands and their order from the advertised major version.
fun chromeBrandVersions(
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

private fun inferPlatform(userAgent: String): String? =
    when {
        userAgent.contains("Android", ignoreCase = true) -> "Android"
        userAgent.contains("Windows", ignoreCase = true) -> "Windows"
        userAgent.contains("iPhone", ignoreCase = true) ||
            userAgent.contains("iPad", ignoreCase = true) ||
            userAgent.contains("iPod", ignoreCase = true) -> "iOS"
        userAgent.contains("Macintosh", ignoreCase = true) ||
            userAgent.contains("Mac OS X", ignoreCase = true) -> "macOS"
        userAgent.contains("CrOS", ignoreCase = true) -> "Chrome OS"
        userAgent.contains("Linux", ignoreCase = true) -> "Linux"
        else -> null
    }

private fun inferMobile(
    userAgent: String,
    defaultMobile: Boolean,
): Boolean =
    when {
        userAgent.contains("iPad", ignoreCase = true) -> false
        userAgent.contains("Mobile", ignoreCase = true) ||
            userAgent.contains("iPhone", ignoreCase = true) ||
            userAgent.contains("iPod", ignoreCase = true) -> true
        userAgent.contains("Windows", ignoreCase = true) ||
            userAgent.contains("Macintosh", ignoreCase = true) ||
            userAgent.contains("Mac OS X", ignoreCase = true) ||
            userAgent.contains("X11", ignoreCase = true) ||
            userAgent.contains("CrOS", ignoreCase = true) ||
            userAgent.contains("Android", ignoreCase = true) -> false
        else -> defaultMobile
    }

private val NON_CHROME_GREASE_BRAND =
    ClientHintsBrand(
        brand = "Not?A_Brand",
        majorVersion = "99",
        fullVersion = "99.0.0.0",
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
private val CHROME_VERSION_REGEX = """(?:Chrome|Chromium)/(\d+)(\.[\d.]+)?""".toRegex()
