package app.akaread.network.adblock

import app.akaread.network.safeTopPrivateDomain
import okhttp3.HttpUrl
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

    private const val STREAM_BUFFER_SIZE = 65_536

    fun parse(
        sources: Iterable<String>,
        includeBuiltInBaseline: Boolean = true,
    ): AdBlockIndex {
        var totalChars = 0L
        for (source in sources) {
            totalChars += source.length
        }
        val state = ParseState(includeBuiltInBaseline, estimateBlockedCapacity(totalChars))
        for (source in sources) {
            if (state.isFull) break
            var lineStart = 0
            val length = source.length
            while (lineStart <= length && !state.isFull) {
                var lineEnd = source.indexOf('\n', lineStart)
                val nextStart: Int
                if (lineEnd == -1) {
                    lineEnd = length
                    nextStart = length + 1
                } else {
                    nextStart = lineEnd + 1
                    if (lineEnd > lineStart && source[lineEnd - 1] == '\r') {
                        lineEnd--
                    }
                }
                parseLine(source, lineStart, lineEnd, state)
                lineStart = nextStart
            }
        }
        return state.toIndex()
    }

    fun parseFiles(
        files: Iterable<File>,
        includeBuiltInBaseline: Boolean = true,
    ): AdBlockIndex {
        var totalBytes = 0L
        for (file in files) {
            totalBytes += file.length()
        }
        val state = ParseState(includeBuiltInBaseline, estimateBlockedCapacity(totalBytes))
        for (file in files) {
            if (state.isFull) break
            runCatching {
                file.bufferedReader(Charsets.UTF_8, STREAM_BUFFER_SIZE).use { reader ->
                    while (!state.isFull) {
                        val rawLine = reader.readLine() ?: break
                        parseLine(rawLine, 0, rawLine.length, state)
                    }
                }
            }
        }
        return state.toIndex()
    }

    private fun estimateBlockedCapacity(totalSize: Long): Int {
        if (totalSize <= 0L) return 64
        val estimatedRules = (totalSize / 36L).coerceIn(64L, MAX_RULES_PER_LOAD.toLong()).toInt()
        return (estimatedRules * 4) / 3 + 1
    }

    private class ParseState(
        includeBuiltInBaseline: Boolean,
        blockedCapacity: Int,
    ) {
        val blocked = HashSet<String>(blockedCapacity)
        val thirdParty = HashSet<String>(if (blockedCapacity > 1024) blockedCapacity / 4 else 64)
        val exceptions = HashSet<String>(64)
        val pathTokens = LinkedHashSet<String>()
        var count: Int = 0

        val isFull: Boolean
            get() = count >= MAX_RULES_PER_LOAD

        init {
            if (includeBuiltInBaseline) {
                blocked.addAll(CLEAN_ROOM_BASELINE_AD_HOSTS)
                pathTokens.addAll(CLEAN_ROOM_BASELINE_PATH_TOKENS)
            }
        }

        fun toIndex(): AdBlockIndex =
            AdBlockIndex(
                blockedDomains = blocked,
                thirdPartyBlockedDomains = thirdParty,
                exceptionDomains = exceptions,
                blockedPathTokens = pathTokens.toList(),
            )
    }

    private fun parseLine(
        rawLine: String,
        lineStart: Int,
        lineEnd: Int,
        state: ParseState,
    ) {
        if (state.isFull) return
        var start = lineStart
        var end = lineEnd
        while (start < end && rawLine[start].isWhitespace()) start++
        while (end > start && rawLine[end - 1].isWhitespace()) end--
        if (start >= end) return

        val first = rawLine[start]
        if (first == '!' || first == '#' || first == '[') return

        var firstHash = -1
        var hashPos = indexOfChar(rawLine, '#', start, end)
        while (hashPos != -1) {
            if (firstHash == -1) firstHash = hashPos
            if (hashPos + 1 < end) {
                val next = rawLine[hashPos + 1]
                if (next == '#') return
                if ((next == '@' || next == '?') && hashPos + 2 < end && rawLine[hashPos + 2] == '#') {
                    return
                }
            }
            hashPos = indexOfChar(rawLine, '#', hashPos + 1, end)
        }

        when {
            end - start >= 4 &&
                first == '@' &&
                rawLine[start + 1] == '@' &&
                rawLine[start + 2] == '|' &&
                rawLine[start + 3] == '|' -> {
                val dollar = indexOfChar(rawLine, '$', start + 4, end)
                val domainEnd = if (dollar != -1) dollar else end
                val domain = extractAbpDomain(rawLine, start + 4, domainEnd)
                if (domain != null) {
                    state.exceptions.add(domain)
                    state.count++
                }
            }
            end - start >= 2 && first == '|' && rawLine[start + 1] == '|' -> {
                val dollar = indexOfChar(rawLine, '$', start + 2, end)
                val domainEnd = if (dollar != -1) dollar else end
                val domain = extractAbpDomain(rawLine, start + 2, domainEnd)
                if (domain != null) {
                    if (dollar == -1) {
                        state.blocked.add(domain)
                    } else {
                        classifyAbpDomainWithOptions(rawLine, dollar + 1, end, domain, state)
                    }
                    state.count++
                }
            }
            first == '/' -> {
                if (rawLine[end - 1] == '/') return
                val dollar = indexOfChar(rawLine, '$', start, end)
                var tokenEnd = if (dollar != -1) dollar else end
                while (tokenEnd > start && rawLine[tokenEnd - 1].isWhitespace()) tokenEnd--
                if (tokenEnd - start >= 6 &&
                    indexOfChar(rawLine, '*', start, tokenEnd) == -1 &&
                    state.pathTokens.size < MAX_PATH_TOKENS
                ) {
                    state.pathTokens.add(rawLine.substring(start, tokenEnd).lowercase(Locale.ROOT))
                    state.count++
                }
            }
            else -> {
                parseHostsLine(rawLine, start, if (firstHash != -1) firstHash else end, state)
            }
        }
    }

    private fun classifyAbpDomainWithOptions(
        line: String,
        optionsStart: Int,
        optionsEnd: Int,
        domain: String,
        state: ParseState,
    ) {
        var hasThirdParty = false
        var hasFirstPartyOnly = false
        var pos = optionsStart
        while (pos <= optionsEnd) {
            val comma = indexOfChar(line, ',', pos, optionsEnd)
            val tokEnd = if (comma != -1) comma else optionsEnd
            val tokLen = tokEnd - pos
            if ((tokLen == 11 && line.regionMatches(pos, "third-party", 0, 11, ignoreCase = true)) ||
                (tokLen == 2 && line.regionMatches(pos, "3p", 0, 2, ignoreCase = true))
            ) {
                hasThirdParty = true
                break
            }
            if ((tokLen == 12 && line.regionMatches(pos, "~third-party", 0, 12, ignoreCase = true)) ||
                (tokLen == 3 && line.regionMatches(pos, "~3p", 0, 3, ignoreCase = true))
            ) {
                hasFirstPartyOnly = true
            }
            if (comma == -1) break
            pos = comma + 1
        }
        if (hasThirdParty) {
            state.thirdParty.add(domain)
        } else if (!hasFirstPartyOnly) {
            state.blocked.add(domain)
        }
    }

    private fun extractAbpDomain(
        line: String,
        start: Int,
        end: Int,
    ): String? {
        var s = start
        var e =
            if (end > start && line[end - 1] == '^') {
                end - 1
            } else {
                if (indexOfChar(line, '^', start, end) != -1) return null
                if (indexOfChar(line, '/', start, end) != -1) return null
                end
            }
        while (s < e && line[s].isWhitespace()) s++
        while (e > s && line[e - 1].isWhitespace()) e--
        if (s < e && line[s] == '.') s++
        return normalizeRuleDomain(line, s, e)
    }

    private fun parseHostsLine(
        line: String,
        start: Int,
        limit: Int,
        state: ParseState,
    ) {
        var end = limit
        while (end > start && line[end - 1].isWhitespace()) end--
        if (start >= end) return

        var t0End = start
        while (t0End < end && !isAsciiRegexWhitespace(line[t0End])) t0End++
        var pos = t0End
        while (pos < end && isAsciiRegexWhitespace(line[pos])) pos++

        if (pos >= end) {
            val host = normalizeRuleDomain(line, start, t0End)
            if (host != null) {
                state.blocked.add(host)
                state.count++
            }
            return
        }

        if (!isHostsSinkholeIp(line, start, t0End)) return

        while (pos < end && !state.isFull) {
            val tokStart = pos
            while (pos < end && !isAsciiRegexWhitespace(line[pos])) pos++
            val host = normalizeRuleDomain(line, tokStart, pos)
            if (host != null) {
                state.blocked.add(host)
                state.count++
            }
            while (pos < end && isAsciiRegexWhitespace(line[pos])) pos++
        }
    }

    private fun isHostsSinkholeIp(
        line: String,
        start: Int,
        end: Int,
    ): Boolean =
        when (end - start) {
            2 -> line[start] == ':' && line[start + 1] == ':'
            3 -> line[start] == ':' && line[start + 1] == ':' && line[start + 2] == '1'
            7 -> line.regionMatches(start, "0.0.0.0", 0, 7)
            9 -> line.regionMatches(start, "127.0.0.1", 0, 9)
            else -> false
        }

    private fun normalizeRuleDomain(
        line: String,
        start: Int,
        end: Int,
    ): String? {
        var s = start
        var e = end
        while (s < e && line[s].isWhitespace()) s++
        while (e > s && line[e - 1].isWhitespace()) e--
        if (e - s >= 4 && line.regionMatches(s, "www.", 0, 4, ignoreCase = true)) {
            s += 4
        }
        val len = e - s
        if (len <= 0) return null
        if (line[s] == '.' || line[e - 1] == '.') return null

        var hasDot = false
        var hasUpper = false
        var prevDot = false
        for (i in s until e) {
            val c = line[i]
            when {
                c in 'a'..'z' || c in '0'..'9' || c == '-' -> prevDot = false
                c in 'A'..'Z' -> {
                    hasUpper = true
                    prevDot = false
                }
                c == '.' -> {
                    if (prevDot) return null
                    hasDot = true
                    prevDot = true
                }
                else -> return null
            }
        }
        if (!hasDot) return null
        val sub = line.substring(s, e)
        return if (hasUpper) sub.lowercase(Locale.ROOT) else sub
    }

    private fun indexOfChar(
        s: String,
        ch: Char,
        start: Int,
        end: Int,
    ): Int {
        val limit = end.coerceAtMost(s.length)
        for (i in start.coerceAtLeast(0) until limit) {
            if (s[i] == ch) return i
        }
        return -1
    }

    private fun isAsciiRegexWhitespace(c: Char): Boolean =
        c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u000B' || c == '\u000C'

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
    private val loadLock = Any()

    @Volatile
    private var cachedListsLoaded: Boolean = cacheDir == null

    val ruleCount: Int
        get() = indexRef.get().ruleCount

    val isCachedListsLoaded: Boolean
        get() = cachedListsLoaded

    fun ensureCachedListsLoaded() {
        if (cachedListsLoaded) return
        synchronized(loadLock) {
            if (cachedListsLoaded) return
            loadCachedListsLocked(resetIfEmpty = false)
            cachedListsLoaded = true
        }
    }

    fun loadFromStrings(
        lists: Iterable<String>,
        includeBuiltInBaseline: Boolean = true,
    ) {
        val parsed = AdBlockRuleParser.parse(lists, includeBuiltInBaseline = includeBuiltInBaseline)
        synchronized(loadLock) {
            indexRef.set(parsed)
            cachedListsLoaded = true
        }
    }

    fun loadCachedLists() {
        synchronized(loadLock) {
            loadCachedListsLocked(resetIfEmpty = true)
            cachedListsLoaded = true
        }
    }

    private fun loadCachedListsLocked(resetIfEmpty: Boolean) {
        val dir = cacheDir ?: return
        if (!dir.isDirectory) return
        val files =
            dir
                .listFiles { file -> file.isFile && file.name.endsWith(".txt") }
                .orEmpty()
                .sortedBy { it.name }
        if (files.isEmpty()) {
            if (resetIfEmpty) {
                indexRef.set(AdBlockRuleParser.parse(emptyList(), includeBuiltInBaseline = true))
            }
            return
        }
        indexRef.set(AdBlockRuleParser.parseFiles(files, includeBuiltInBaseline = true))
    }

    fun updateFilterLists(
        client: OkHttpClient,
        rawUrls: String,
    ): Int {
        val dir = cacheDir ?: return 0
        dir.mkdirs()
        val urls = parseFilterListUrls(rawUrls)
        if (urls.isEmpty()) {
            synchronized(loadLock) {
                dir.listFiles { file -> file.isFile && file.name.endsWith(".txt") }?.forEach { it.delete() }
                indexRef.set(AdBlockRuleParser.parse(emptyList(), includeBuiltInBaseline = true))
                cachedListsLoaded = true
            }
            return 0
        }

        val downloaded = mutableListOf<String>()
        for (url in urls) {
            val request = Request.Builder().url(url).build()
            runCatching {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    val source = response.body.source()
                    if (source.request(MAX_LIST_BYTES)) {
                        throw IOException("Filter list exceeds $MAX_LIST_BYTES bytes")
                    }
                    downloaded += source.readUtf8()
                }
            }
        }
        if (downloaded.isEmpty()) {
            ensureCachedListsLoaded()
            return 0
        }

        val parsed = AdBlockRuleParser.parse(downloaded, includeBuiltInBaseline = true)
        synchronized(loadLock) {
            val writtenNames = HashSet<String>(downloaded.size)
            downloaded.forEachIndexed { idx, text ->
                val targetName = "list_$idx.txt"
                val target = File(dir, targetName)
                val temp = File(dir, "$targetName.tmp")
                runCatching {
                    temp.writeText(text)
                    if (!temp.renameTo(target)) {
                        target.writeText(text)
                        temp.delete()
                    }
                    writtenNames += targetName
                }.onFailure {
                    temp.delete()
                }
            }
            if (writtenNames.isNotEmpty()) {
                dir
                    .listFiles { file -> file.isFile && file.name.endsWith(".txt") && file.name !in writtenNames }
                    ?.forEach { it.delete() }
            }
            indexRef.set(parsed)
            cachedListsLoaded = true
        }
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
        if (isSameSite) {
            return AdBlockDecision.ALLOW
        }

        ensureCachedListsLoaded()
        val index = indexRef.get()
        if (matchesDomainSet(reqHost, index.exceptionDomains)) {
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

        ensureCachedListsLoaded()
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
