package eu.kanade.tachiyomi.network

import android.webkit.CookieManager
import androidx.webkit.CookieManagerCompat
import androidx.webkit.WebViewFeature
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

class AndroidCookieJar : CookieJar {
    private val manager by lazy { CookieManager.getInstance() }

    override fun saveFromResponse(
        url: HttpUrl,
        cookies: List<Cookie>,
    ) {
        val urlString = url.toString()

        cookies.forEach { manager.setCookie(urlString, it.toString()) }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> = get(url)

    fun get(url: HttpUrl): List<Cookie> {
        val cookies = manager.getCookie(url.toString())

        return if (cookies != null && cookies.isNotEmpty()) {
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
        val urlString = url.toString()
        if (WebViewFeature.isFeatureSupported(WebViewFeature.GET_COOKIE_INFO)) {
            return CookieManagerCompat
                .getCookieInfo(manager, urlString)
                .mapNotNull { Cookie.parse(url, it) }
                .filter { cookieNames == null || it.name in cookieNames }
                .onEach { cookie ->
                    val domain = if (cookie.hostOnly) "" else "; Domain=${cookie.domain}"
                    val secure = if (cookie.secure) "; Secure" else ""
                    manager.setCookie(urlString, "${cookie.name}=; Max-Age=$maxAge; Path=${cookie.path}$domain$secure")
                }.size
        }

        val names = get(url).map { it.name }.filter { cookieNames == null || it in cookieNames }
        for (name in names) {
            manager.setCookie(urlString, "$name=; Max-Age=$maxAge")
            manager.setCookie(urlString, "$name=; Max-Age=$maxAge; Path=/")
        }
        return names.size
    }

    fun removeAll() {
        manager.removeAllCookies {}
    }
}
