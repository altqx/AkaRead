package app.akaread.network.cookie

import android.webkit.CookieManager
import androidx.webkit.CookieManagerCompat
import androidx.webkit.WebViewFeature
import app.akaread.extension.abi.WebViewPackageSpoofGate
import app.akaread.network.safeTopPrivateDomain
import okhttp3.Cookie
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import timber.log.Timber
import java.util.Locale

class CookieStoreManager {
    private fun cookieManagerOrNull(): CookieManager? =
        WebViewPackageSpoofGate.withSpoofing { runCatching { CookieManager.getInstance() }.getOrNull() }

    fun getCookiesForUrl(url: HttpUrl): List<ManagedCookie> {
        val manager = cookieManagerOrNull() ?: return emptyList()
        val urlString = url.toString()
        return runCatching {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.GET_COOKIE_INFO)) {
                CookieManagerCompat
                    .getCookieInfo(manager, urlString)
                    .mapNotNull { rawHeader -> parseSetCookieHeader(url, rawHeader) }
                    .distinctBy { Triple(it.normalizedDomain(), it.name, it.path) }
            } else {
                val raw = manager.getCookie(urlString).orEmpty()
                if (raw.isBlank()) return@runCatching emptyList()
                raw.split(';').mapNotNull { pair ->
                    val parsed = Cookie.parse(url, pair.trim()) ?: return@mapNotNull null
                    ManagedCookie(
                        domain = parsed.domain.lowercase(Locale.ROOT),
                        name = parsed.name,
                        value = parsed.value,
                        path = parsed.path,
                        hostOnly = parsed.hostOnly,
                        expiresAtEpochSeconds = if (parsed.persistent) parsed.expiresAt / 1000L else null,
                        secure = parsed.secure,
                        httpOnly = parsed.httpOnly,
                        sameSite = CookieSameSite.UNSPECIFIED,
                    )
                }
            }
        }.onFailure { Timber.w(it, "Failed to inspect cookies for %s", url.host) }
            .getOrDefault(emptyList())
    }

    fun getCookiesForUrls(urls: Collection<HttpUrl>): List<ManagedCookie> {
        val seen = LinkedHashMap<String, ManagedCookie>()
        for (url in urls) {
            for (cookie in getCookiesForUrl(url)) {
                val key = "${cookie.normalizedDomain()}|${cookie.name}|${cookie.path}|${cookie.hostOnly}"
                seen.putIfAbsent(key, cookie)
            }
        }
        return seen.values.sortedWith(compareBy<ManagedCookie> { it.normalizedDomain() }.thenBy { it.name })
    }

    fun importCookies(
        rawText: String,
        requiredSourceUrl: HttpUrl? = null,
    ): CookieImportReport {
        val parsed = CookieImportCodec.parseAuto(rawText)
        val report = CookieDomainValidator.filterForImport(parsed, requiredSourceUrl = requiredSourceUrl)
        if (report.accepted.isNotEmpty()) {
            setCookies(report.accepted)
        }
        return report
    }

    fun setCookies(cookies: List<ManagedCookie>) {
        val manager = cookieManagerOrNull() ?: return
        runCatching {
            for (cookie in cookies) {
                manager.setCookie(cookie.targetUrl(), cookie.toSetCookieHeader())
            }
            manager.flush()
        }.onFailure { Timber.w(it, "Failed to write cookies") }
    }

    fun deleteCookie(cookie: ManagedCookie) {
        val manager = cookieManagerOrNull() ?: return
        runCatching {
            manager.setCookie(cookie.targetUrl(), cookie.toDeleteCookieHeader())
            manager.flush()
        }.onFailure { Timber.w(it, "Failed to delete cookie %s", cookie.name) }
    }

    fun clearForUrl(url: HttpUrl): Int {
        val cookies = getCookiesForUrl(url)
        val manager = cookieManagerOrNull() ?: return 0
        runCatching {
            for (cookie in cookies) {
                manager.setCookie(cookie.targetUrl(), cookie.toDeleteCookieHeader())
            }
            if (cookies.isNotEmpty()) manager.flush()
        }.onFailure { Timber.w(it, "Failed to clear cookies for %s", url.host) }
        return cookies.size
    }

    companion object {
        internal fun parseSetCookieHeader(
            url: HttpUrl,
            rawHeader: String,
        ): ManagedCookie? {
            val parsed = Cookie.parse(url, rawHeader) ?: return null
            val sameSite = extractSameSiteAttribute(rawHeader)
            return ManagedCookie(
                domain = parsed.domain.lowercase(Locale.ROOT),
                name = parsed.name,
                value = parsed.value,
                path = parsed.path,
                hostOnly = parsed.hostOnly,
                expiresAtEpochSeconds = if (parsed.persistent) parsed.expiresAt / 1000L else null,
                secure = parsed.secure,
                httpOnly = parsed.httpOnly,
                sameSite = sameSite,
            )
        }

        private fun extractSameSiteAttribute(rawHeader: String): CookieSameSite {
            for (part in rawHeader.split(';').drop(1)) {
                val trimmed = part.trim()
                if (trimmed.startsWith("samesite=", ignoreCase = true)) {
                    return CookieSameSite.parse(trimmed.substringAfter('='))
                }
            }
            return CookieSameSite.UNSPECIFIED
        }

        fun candidateUrlsForSource(
            baseUrl: String,
            homeUrl: String? = null,
            effectiveUrl: String? = null,
        ): List<HttpUrl> {
            val result = LinkedHashSet<HttpUrl>()
            listOfNotNull(baseUrl, homeUrl, effectiveUrl).forEach { raw ->
                val url = raw.toHttpUrlOrNull() ?: return@forEach
                result += url
                url.safeTopPrivateDomain()?.let { top ->
                    "${url.scheme}://$top/".toHttpUrlOrNull()?.let { result += it }
                }
            }
            return result.toList()
        }
    }
}
