package app.akaread.network

import app.akaread.network.dns.parseNumericIpLiteral
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Locale

internal fun HttpUrl.safeTopPrivateDomain(): String? {
    val hostLower = host.lowercase(Locale.ROOT).trimEnd('.')
    if (hostLower.isEmpty() || parseNumericIpLiteral(hostLower) != null) return null
    val okHttpResult =
        try {
            return topPrivateDomain()?.lowercase(Locale.ROOT)
        } catch (_: IllegalStateException) {
            // OkHttp's Android AssetPublicSuffixList throws in plain JVM tests without AssetManager.
            null
        }
    if (okHttpResult != null) return okHttpResult
    return fallbackTopPrivateDomain(hostLower)
}

internal fun safeTopPrivateDomainForHost(rawHost: String): String? {
    val host = rawHost.trim().removePrefix(".").removeSuffix(".").lowercase(Locale.ROOT)
    if (host.isEmpty() || parseNumericIpLiteral(host) != null) return null
    val url = "https://$host/".toHttpUrlOrNull() ?: return null
    return url.safeTopPrivateDomain()
}

private fun fallbackTopPrivateDomain(host: String): String? {
    val labels = host.split('.').filter { it.isNotEmpty() }
    if (labels.size < 2) return null
    val lastTwo = "${labels[labels.size - 2]}.${labels[labels.size - 1]}"
    if (lastTwo in MULTI_LABEL_PUBLIC_SUFFIXES) {
        if (labels.size < 3) return null
        return "${labels[labels.size - 3]}.$lastTwo"
    }
    return lastTwo
}

private val MULTI_LABEL_PUBLIC_SUFFIXES: Set<String> =
    setOf(
        "co.uk",
        "org.uk",
        "ac.uk",
        "gov.uk",
        "me.uk",
        "co.jp",
        "ne.jp",
        "or.jp",
        "ac.jp",
        "go.jp",
        "com.au",
        "net.au",
        "org.au",
        "edu.au",
        "com.br",
        "net.br",
        "org.br",
        "com.cn",
        "net.cn",
        "org.cn",
        "co.kr",
        "or.kr",
        "com.tw",
        "org.tw",
        "co.nz",
        "co.in",
        "co.id",
        "com.sg",
        "com.hk",
        "com.mx",
        "com.tr",
        "com.ua",
        "com.pl",
        "github.io",
        "gitlab.io",
        "pages.dev",
        "workers.dev",
        "blogspot.com",
    )
