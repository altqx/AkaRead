package eu.kanade.tachiyomi.network

import android.webkit.CookieManager
import androidx.webkit.CookieManagerCompat
import androidx.webkit.WebViewFeature
import app.akaread.extension.abi.WebViewPackageSpoofGate
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

class AndroidCookieJar : CookieJar {
    @Volatile
    private var cachedManager: CookieManager? = null

    private fun cookieManagerOrNull(): CookieManager? {
        cachedManager?.let { return it }
        return WebViewPackageSpoofGate
            .withSpoofing { runCatching { CookieManager.getInstance() }.getOrNull() }
            ?.also { cachedManager = it }
    }

    override fun saveFromResponse(
        url: HttpUrl,
        cookies: List<Cookie>,
    ) {
        val manager = cookieManagerOrNull() ?: return
        val urlString = url.toString()

        runCatching {
            cookies.forEach { manager.setCookie(urlString, it.toString()) }
            manager.flush()
        }.getOrNull()
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> = get(url)

    fun get(url: HttpUrl): List<Cookie> {
        val manager = cookieManagerOrNull() ?: return emptyList()
        val cookies = runCatching { manager.getCookie(url.toString()) }.getOrNull()

        return if (!cookies.isNullOrEmpty()) {
            cookies.split(";").mapNotNull { Cookie.parse(url, it) }
        } else {
            emptyList()
        }
    }

    fun remove(
        url: HttpUrl,
        cookieNames: List<String>? = null,
        maxAge: Int = -1,
    ): Int {
        val manager = cookieManagerOrNull() ?: return 0
        val urlString = url.toString()
        return runCatching {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.GET_COOKIE_INFO)) {
                val count =
                    CookieManagerCompat
                        .getCookieInfo(manager, urlString)
                        .mapNotNull { Cookie.parse(url, it) }
                        .filter { cookieNames == null || it.name in cookieNames }
                        .onEach { cookie ->
                            val domain = if (cookie.hostOnly) "" else "; Domain=${cookie.domain}"
                            val secure = if (cookie.secure) "; Secure" else ""
                            manager.setCookie(urlString, "${cookie.name}=; Max-Age=$maxAge; Path=${cookie.path}$domain$secure")
                        }.size
                if (count > 0) manager.flush()
                return@runCatching count
            }

            val names = get(url).map { it.name }.filter { cookieNames == null || it in cookieNames }
            val domains = cookieDomainHierarchy(url)
            for (name in names) {
                manager.setCookie(urlString, "$name=; Max-Age=$maxAge")
                manager.setCookie(urlString, "$name=; Max-Age=$maxAge; Path=/")
                for (domain in domains) {
                    manager.setCookie(urlString, "$name=; Max-Age=$maxAge; Path=/; Domain=$domain")
                    manager.setCookie(urlString, "$name=; Max-Age=$maxAge; Path=/; Domain=.$domain")
                }
            }
            if (names.isNotEmpty()) manager.flush()
            names.size
        }.getOrDefault(0)
    }

    fun removeAll() {
        val manager = cookieManagerOrNull() ?: return
        runCatching {
            manager.removeAllCookies {}
            manager.flush()
        }.getOrNull()
    }

    private fun cookieDomainHierarchy(url: HttpUrl): List<String> {
        val topPrivateDomain = url.topPrivateDomain() ?: return listOf(url.host)
        return buildList {
            var current = url.host
            while (current.isNotEmpty()) {
                add(current)
                if (current == topPrivateDomain) break
                current = current.substringAfter('.', "")
            }
        }
    }
}
