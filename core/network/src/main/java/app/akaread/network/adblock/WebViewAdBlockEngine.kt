package app.akaread.network.adblock

import app.akaread.network.safeTopPrivateDomain
import okhttp3.HttpUrl
import app.akaread.network.safeTopPrivateDomain
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

enum class AdBlockDecision {
    ALLOW,
    BLOCK,
}

data class AdBlockIndex(
    val blockedDomains: Set<String> = emptySet(),
    val thirdPartyBlockedDomains: Set<String> = emptySet(),
    val exceptionDomains: Set<String> = emptySet(),
    val blockedPathTokens: List<String> = emptyList(),
) {
    val ruleCount: Int
        get() = blockedDomains.size + thirdPartyBlockedDomains.size + exceptionDomains.size + blockedPathTokens.size
}

object AdBlockRuleParser {
    private const val MAX_RULES_PER_LOAD = 250_000
    private const val MAX_PATH_TOKENS = 256

    fun parse(
        sources: Iterable<String>,
        includeBuiltInBaseline: Boolean = true,
    ): AdBlockIndex {
        val blocked = HashSet<String>(1024)
        val thirdParty = HashSet<String>(512)
        val exceptions = HashSet<String>(128)
        val pathTokens = LinkedHashSet<String>()

        if (includeBuiltInBaseline) {
            blocked.addAll(CLEAN_ROOM_BASELINE_AD_HOSTS)
            pathTokens.addAll(CLEAN_ROOM_BASELINE_PATH_TOKENS)
        }

        var count = 0
        for (source in sources) {
            for (rawLine in source.lineSequence()) {
                if (count >= MAX_RULES_PER_LOAD) break
                val line = rawLine.trim()
                if (line.isEmpty() || line.startsWith("!") || line.startsWith("#") || line.startsWith("[")) continue
                if ("##" in line || "#@#" in line || "#?#" in line) continue

                when {
                    line.startsWith("@@||") -> {
                        val domain = extractAbpDomain(line.removePrefix("@@||"))
                        if (domain != null) {
                            exceptions.add(domain)
                            count++
                        }
                    }
                    line.startsWith("||") -> {
                        val body = line.removePrefix("||")
                        val optionsPart = body.substringAfter('$', "")
                        val domain = extractAbpDomain(body)
                        if (domain != null) {
                            val opts = optionsPart.lowercase(Locale.ROOT).split(',')
                            if ("third-party" in opts || "3p" in opts) {
                                thirdParty.add(domain)
                            } else if ("~third-party" !in opts && "~3p" !in opts) {
                                blocked.add(domain)
                            }
                            count++
                        }
                    }
                    line.startsWith("/") && line.endsWith("/") -> continue
                    line.startsWith("/") -> {
                        val token = line.substringBefore('$').trim().lowercase(Locale.ROOT)
                        if (token.length >= 6 && '*' !in token && pathTokens.size < MAX_PATH_TOKENS) {
                            pathTokens.add(token)
                            count++
                        }
                    }
                    else -> {
                        val hostLine = parseHostsLine(line)
                        if (hostLine != null) {
                            for (host in hostLine) {
                                blocked.add(host)
                                count++
                                if (count >= MAX_RULES_PER_LOAD) break
                            }
                        }
                    }
                }
            }
        }

        return AdBlockIndex(
            blockedDomains = blocked,
            thirdPartyBlockedDomains = thirdParty,
            exceptionDomains = exceptions,
            blockedPathTokens = pathTokens.toList(),
        )
    }

    private fun extractAbpDomain(afterAnchor: String): String? {
        val beforeOptions = afterAnchor.substringBefore('$')
        val clean =
            when {
                beforeOptions.endsWith("^") -> beforeOptions.dropLast(1)
                '^' in beforeOptions -> return null
                '/' in beforeOptions -> return null
                else -> beforeOptions
            }.trim().lowercase(Locale.ROOT).removePrefix(".")
        return normalizeRuleDomain(clean)
    }

    private fun parseHostsLine(line: String): List<String>? {
        val withoutComment = line.substringBefore('#').trim()
        if (withoutComment.isEmpty()) return null
        val tokens = withoutComment.split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return null

        val candidateHosts =
            if (tokens.size >= 2 && (tokens[0] == "0.0.0.0" || tokens[0] == "127.0.0.1" || tokens[0] == "::" || tokens[0] == "::1")) {
                tokens.drop(1)
            } else if (tokens.size == 1) {
                tokens
            } else {
                return null
            }

        val valid = candidateHosts.mapNotNull(::normalizeRuleDomain)
        return valid.takeIf { it.isNotEmpty() }
    }

    private fun normalizeRuleDomain(raw: String): String? {
        val host = raw.trim().lowercase(Locale.ROOT).removePrefix("www.")
        if (host.isEmpty() || '.' !in host || host == "localhost" || host == "localdomain") return null
        if (host.any { it !in 'a'..'z' && it !in '0'..'9' && it != '-' && it != '.' }) return null
        if (host.startsWith('.') || host.endsWith('.') || ".." in host) return null
        return host
    }

    private val WHITESPACE_REGEX = "\\s+".toRegex()

    internal val CLEAN_ROOM_BASELINE_AD_HOSTS: Set<String> =
        setOf(
            "doubleclick.net",
            "googlesyndication.com",
            "googleadservices.com",
            "adservice.google.com",
            "pagead2.googlesyndication.com",
            "popads.net",
            "popcash.net",
            "propellerads.com",
            "exoclick.com",
            "exosrv.com",
            "realsrv.com",
            "juicyads.com",
            "trafficjunky.net",
            "trafficfactory.biz",
            "adsterra.com",
            "highperformanceformat.com",
            "effectivegatecpm.com",
            "profitablegatecpm.com",
            "topcreativeformat.com",
            "taboola.com",
            "outbrain.com",
            "mgid.com",
            "revcontent.com",
            "adnxs.com",
            "criteo.com",
            "criteo.net",
            "pubmatic.com",
            "rubiconproject.com",
            "openx.net",
            "amazon-adsystem.com",
            "adsrvr.org",
            "adcolony.com",
            "unityads.unity3d.com",
            "applovin.com",
            "vungle.com",
            "tapjoy.com",
            "histats.com",
            "clickadu.com",
            "hilltopads.net",
            "onclkds.com",
            "acscdn.com",
            "pushame.com",
            "monetag.com",
        )

    internal val CLEAN_ROOM_BASELINE_PATH_TOKENS: List<String> =
        listOf(
            "/pagead/",
            "/popunder",
            "/adserver/",
            "/ads/pop",
        )
}

class WebViewAdBlockEngine(
    private val enabledProvider: () -> Boolean = { true },
    private val pausedHostsProvider: () -> Set<String> = { emptySet() },
    private val cacheDir: File? = null,
    initialIndex: AdBlockIndex = AdBlockRuleParser.parse(emptyList(), includeBuiltInBaseline = true),
) {
    private val indexRef = AtomicReference(initialIndex)

    val ruleCount: Int
        get() = indexRef.get().ruleCount

    fun loadFromStrings(
        lists: Iterable<String>,
        includeBuiltInBaseline: Boolean = true,
    ) {
        indexRef.set(AdBlockRuleParser.parse(lists, includeBuiltInBaseline = includeBuiltInBaseline))
    }

    fun loadCachedLists() {
        val dir = cacheDir ?: return
        if (!dir.isDirectory) return
        val cachedTexts =
            dir
                .listFiles { file -> file.isFile && file.name.endsWith(".txt") }
                .orEmpty()
                .sortedBy { it.name }
                .mapNotNull { file -> runCatching { file.readText() }.getOrNull() }
        loadFromStrings(cachedTexts, includeBuiltInBaseline = true)
    }

    fun updateFilterLists(
        client: OkHttpClient,
        rawUrls: String,
    ): Int {
        val dir = cacheDir ?: return 0
        dir.mkdirs()
        val urls = parseFilterListUrls(rawUrls)
        dir.listFiles { file -> file.isFile && file.name.endsWith(".txt") }?.forEach { it.delete() }

        val downloaded = mutableListOf<String>()
        urls.forEachIndexed { idx, url ->
            val request = Request.Builder().url(url).build()
            runCatching {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    val source = response.body.source()
                    if (source.request(MAX_LIST_BYTES)) {
                        throw IOException("Filter list exceeds $MAX_LIST_BYTES bytes")
                    }
                    val text = source.readUtf8()
                    File(dir, "list_$idx.txt").writeText(text)
                    downloaded += text
                }
            }
        }
        loadFromStrings(downloaded, includeBuiltInBaseline = true)
        return downloaded.size
    }

    fun evaluate(
        requestUrl: HttpUrl,
        pageUrl: HttpUrl?,
        isMainFrame: Boolean,
    ): AdBlockDecision {
        if (!enabledProvider()) return AdBlockDecision.ALLOW
        if (isMainFrame) return AdBlockDecision.ALLOW

        val pageHost = pageUrl?.host?.lowercase(Locale.ROOT)
        if (pageHost != null && isSitePaused(pageHost, pageUrl.safeTopPrivateDomain())) {
            return AdBlockDecision.ALLOW
        }

        val reqHost = requestUrl.host.lowercase(Locale.ROOT)
        if (isSafetyAllowlisted(reqHost, requestUrl.encodedPath)) {
            return AdBlockDecision.ALLOW
        }

        val reqTopDomain = requestUrl.safeTopPrivateDomain()
        val pageTopDomain = pageUrl?.safeTopPrivateDomain()
        val isSameSite =
            (pageHost != null && reqHost == pageHost) ||
                (reqTopDomain != null && pageTopDomain != null && reqTopDomain == pageTopDomain)

        val index = indexRef.get()
        if (matchesDomainSet(reqHost, index.exceptionDomains)) {
            return AdBlockDecision.ALLOW
        }
        if (isSameSite) {
            return AdBlockDecision.ALLOW
        }
        if (matchesDomainSet(reqHost, index.blockedDomains)) {
            return AdBlockDecision.BLOCK
        }
        if (matchesDomainSet(reqHost, index.thirdPartyBlockedDomains)) {
            return AdBlockDecision.BLOCK
        }
        val path = requestUrl.encodedPath.lowercase(Locale.ROOT)
        for (token in index.blockedPathTokens) {
            if (token in path) return AdBlockDecision.BLOCK
        }
        return AdBlockDecision.ALLOW
    }

    fun shouldBlockPopupNavigation(
        targetUrl: HttpUrl,
        pageUrl: HttpUrl?,
    ): Boolean {
        if (!enabledProvider()) return false
        val pageHost = pageUrl?.host?.lowercase(Locale.ROOT)
        if (pageHost != null && isSitePaused(pageHost, pageUrl.safeTopPrivateDomain())) {
            return false
        }
        val targetHost = targetUrl.host.lowercase(Locale.ROOT)
        if (isSafetyAllowlisted(targetHost, targetUrl.encodedPath)) return false

        val targetTop = targetUrl.safeTopPrivateDomain()
        val pageTop = pageUrl?.safeTopPrivateDomain()
        if (targetTop != null && pageTop != null && targetTop == pageTop) return false

        val index = indexRef.get()
        if (matchesDomainSet(targetHost, index.exceptionDomains)) return false
        return matchesDomainSet(targetHost, index.blockedDomains) ||
            matchesDomainSet(targetHost, index.thirdPartyBlockedDomains)
    }

    private fun isSitePaused(
        pageHost: String,
        pageTopDomain: String?,
    ): Boolean {
        val paused = pausedHostsProvider()
        if (paused.isEmpty()) return false
        return pageHost in paused || (pageTopDomain != null && pageTopDomain.lowercase(Locale.ROOT) in paused)
    }

    private fun isSafetyAllowlisted(
        host: String,
        encodedPath: String,
    ): Boolean {
        if (matchesDomainSet(host, NON_OVERRIDABLE_SAFETY_HOSTS)) return true
        if ((host == "www.google.com" || host == "google.com") && encodedPath.startsWith("/recaptcha")) return true
        return false
    }

    private fun matchesDomainSet(
        host: String,
        domainSet: Set<String>,
    ): Boolean {
        if (domainSet.isEmpty()) return false
        val clean = host.removePrefix("www.")
        if (clean in domainSet || host in domainSet) return true
        var dot = clean.indexOf('.')
        while (dot != -1 && dot + 1 < clean.length) {
            val suffix = clean.substring(dot + 1)
            if (suffix in domainSet) return true
            dot = clean.indexOf('.', dot + 1)
        }
        return false
    }

    companion object {
        private const val MAX_LIST_BYTES = 10L * 1024L * 1024L

        fun parseFilterListUrls(raw: String): List<HttpUrl> =
            raw
                .lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") }
                .mapNotNull { it.toHttpUrlOrNull() }
                .filter { it.isHttps && it.username.isEmpty() && it.password.isEmpty() }
                .distinct()
                .toList()

        // Anti-bot challenge, CAPTCHA, and OAuth/tracker auth domains are never blocked.
        internal val NON_OVERRIDABLE_SAFETY_HOSTS: Set<String> =
            setOf(
                "challenges.cloudflare.com",
                "turnstile.cloudflare.com",
                "cf-assets.com",
                "hcaptcha.com",
                "recaptcha.net",
                "gstatic.com",
                "ddos-guard.net",
                "arkoselabs.com",
                "funcaptcha.com",
                "accounts.google.com",
                "appleid.apple.com",
                "discord.com",
                "github.com",
                "anilist.co",
                "myanimelist.net",
                "mangadex.org",
                "auth.mangadex.org",
            )
    }
}
