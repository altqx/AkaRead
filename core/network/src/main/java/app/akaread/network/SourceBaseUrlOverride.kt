package app.akaread.network

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

data class SourceBaseUrlMapping(
    val sourceId: Long,
    val originalUrl: HttpUrl,
    val overrideUrl: HttpUrl,
) {
    val originalOriginKey: String = originKey(originalUrl)
    val originalBasePath: String = normalizedBasePath(originalUrl)
    val overrideOriginString: String = originString(overrideUrl)
}

object SourceUrlOverrideValidator {
    fun parseAndNormalize(raw: String): HttpUrl? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() || it == '\\' }) return null
        val url = trimmed.toHttpUrlOrNull() ?: return null
        if (url.scheme != "http" && url.scheme != "https") return null
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
        if (url.query != null || url.fragment != null) return null
        if (url.host.isBlank()) return null
        val cleanPath = url.encodedPath.trimEnd('/')
        return url
            .newBuilder()
            .encodedPath(if (cleanPath.isEmpty()) "/" else cleanPath)
            .build()
    }

    fun normalizeString(raw: String): String? = parseAndNormalize(raw)?.toString()?.trimEnd('/')
}

class SourceUrlOverrideRegistry(
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    private data class Snapshot(
        val bySourceId: Map<Long, SourceBaseUrlMapping> = emptyMap(),
        val byOriginKey: Map<String, List<SourceBaseUrlMapping>> = emptyMap(),
        val rawOverrides: Map<Long, String> = emptyMap(),
    )

    private val mutationLock = Any()
    private val snapshot = AtomicReference(Snapshot())

    @Volatile
    private var sourceBaseUrls: Map<Long, String> = emptyMap()

    @Volatile
    private var overrideUrls: Map<Long, String> = emptyMap()

    private var sourcesProvider: (() -> Map<Long, String>)? = null
    private var sourcesLoaded: Boolean = false

    fun hasAnyOverrides(): Boolean = snapshot.get().rawOverrides.isNotEmpty()

    fun registerSourcesProvider(provider: () -> Map<Long, String>) {
        synchronized(mutationLock) {
            sourcesProvider = provider
            sourcesLoaded = false
            if (overrideUrls.isNotEmpty()) {
                rebuildLocked()
            }
        }
    }

    fun invalidateSources() {
        synchronized(mutationLock) {
            sourcesLoaded = false
            if (overrideUrls.isNotEmpty()) {
                rebuildLocked()
            }
        }
    }

    fun updateSources(sourceIdToBaseUrl: Map<Long, String>) {
        synchronized(mutationLock) {
            sourceBaseUrls = sourceIdToBaseUrl.toMap()
            sourcesLoaded = true
            rebuildLocked()
        }
    }

    fun updateOverrides(sourceIdToOverride: Map<Long, String>) {
        synchronized(mutationLock) {
            overrideUrls = sourceIdToOverride.toMap()
            rebuildLocked()
        }
    }

    fun updateOverridesFromJson(encoded: String) {
        updateOverrides(decodeOverrides(encoded))
    }

    fun decodeOverrides(encoded: String): Map<Long, String> {
        if (encoded.isBlank()) return emptyMap()
        return runCatching {
            json
                .decodeFromString<Map<String, String>>(encoded)
                .mapNotNull { (k, v) ->
                    val id = k.toLongOrNull() ?: return@mapNotNull null
                    val normalized = SourceUrlOverrideValidator.normalizeString(v) ?: return@mapNotNull null
                    id to normalized
                }.toMap()
        }.getOrDefault(emptyMap())
    }

    fun encodeOverrides(overrides: Map<Long, String>): String {
        val cleaned =
            overrides
                .mapNotNull { (id, url) ->
                    SourceUrlOverrideValidator.normalizeString(url)?.let { id.toString() to it }
                }.toMap()
        return if (cleaned.isEmpty()) "" else json.encodeToString(cleaned)
    }

    fun overrideForSource(sourceId: Long): String? = snapshot.get().rawOverrides[sourceId]

    fun effectiveHomeUrl(
        sourceId: Long,
        url: String,
    ): String {
        val parsed = url.toHttpUrlOrNull() ?: return url
        val mapping = snapshot.get().bySourceId[sourceId] ?: return url
        return rewriteUrl(parsed, mapping)?.toString() ?: url
    }

    fun findMappingForUrl(url: HttpUrl): SourceBaseUrlMapping? {
        val candidates = snapshot.get().byOriginKey[originKey(url)] ?: return null
        return candidates
            .filter { matchesBasePath(url, it.originalBasePath) }
            .maxByOrNull { it.originalBasePath.length }
    }

    fun rewriteUrl(
        url: HttpUrl,
        mapping: SourceBaseUrlMapping,
    ): HttpUrl? {
        if (originKey(url) != mapping.originalOriginKey) return null
        if (!matchesBasePath(url, mapping.originalBasePath)) return null

        val incomingPath = url.encodedPath
        val suffixPath =
            if (mapping.originalBasePath.isEmpty()) {
                incomingPath
            } else {
                incomingPath.removePrefix(mapping.originalBasePath).ifEmpty { "/" }
            }
        val overrideBasePath = normalizedBasePath(mapping.overrideUrl)
        val combinedPath =
            when {
                overrideBasePath.isEmpty() -> suffixPath
                suffixPath == "/" -> overrideBasePath
                else -> overrideBasePath + suffixPath
            }.ifEmpty { "/" }

        return url
            .newBuilder()
            .scheme(mapping.overrideUrl.scheme)
            .host(mapping.overrideUrl.host)
            .port(mapping.overrideUrl.port)
            .encodedPath(combinedPath)
            .build()
    }

    fun hasOriginCollision(sourceId: Long): Boolean {
        val current = snapshot.get()
        val mapping = current.bySourceId[sourceId] ?: return false
        return (current.byOriginKey[mapping.originalOriginKey]?.size ?: 0) > 1
    }

    private fun rebuildLocked() {
        if (overrideUrls.isEmpty()) {
            snapshot.set(Snapshot())
            return
        }
        if (!sourcesLoaded) {
            sourcesProvider?.invoke()?.let { loaded ->
                sourceBaseUrls = loaded.toMap()
            }
            sourcesLoaded = true
        }
        val bySource = LinkedHashMap<Long, SourceBaseUrlMapping>()
        val byOrigin = LinkedHashMap<String, MutableList<SourceBaseUrlMapping>>()
        val validRaw = LinkedHashMap<Long, String>()

        for ((sourceId, rawOverride) in overrideUrls) {
            val overrideHttpUrl = SourceUrlOverrideValidator.parseAndNormalize(rawOverride) ?: continue
            validRaw[sourceId] = overrideHttpUrl.toString().trimEnd('/')
            val rawOriginal = sourceBaseUrls[sourceId] ?: continue
            val originalHttpUrl = SourceUrlOverrideValidator.parseAndNormalize(rawOriginal) ?: continue
            val mapping = SourceBaseUrlMapping(sourceId, originalHttpUrl, overrideHttpUrl)
            bySource[sourceId] = mapping
            byOrigin.getOrPut(mapping.originalOriginKey) { mutableListOf() }.add(mapping)
        }
        snapshot.set(Snapshot(bySource, byOrigin, validRaw))
    }
}

class BaseUrlRewriteInterceptor(
    private val registry: SourceUrlOverrideRegistry,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val mapping = registry.findMappingForUrl(request.url) ?: return chain.proceed(request)
        val rewrittenUrl = registry.rewriteUrl(request.url, mapping) ?: return chain.proceed(request)

        val builder = request.newBuilder().url(rewrittenUrl).removeHeader("Host")

        request.header("Referer")?.let { referer ->
            referer.toHttpUrlOrNull()?.let { refererUrl ->
                registry.rewriteUrl(refererUrl, mapping)?.let { rewrittenReferer ->
                    builder.header("Referer", rewrittenReferer.toString())
                }
            }
        }
        request.header("Origin")?.let { origin ->
            origin.toHttpUrlOrNull()?.let { originUrl ->
                if (originKey(originUrl) == mapping.originalOriginKey) {
                    builder.header("Origin", mapping.overrideOriginString)
                }
            }
        }
        return chain.proceed(builder.build())
    }
}

private fun originKey(url: HttpUrl): String = "${url.scheme.lowercase(Locale.ROOT)}://${url.host.lowercase(Locale.ROOT)}:${url.port}"

private fun originString(url: HttpUrl): String {
    val host = if (':' in url.host) "[${url.host}]" else url.host
    val portSuffix = if (url.port == HttpUrl.defaultPort(url.scheme)) "" else ":${url.port}"
    return "${url.scheme}://$host$portSuffix"
}

private fun normalizedBasePath(url: HttpUrl): String = url.encodedPath.trimEnd('/').let { if (it == "/") "" else it }

private fun matchesBasePath(
    url: HttpUrl,
    basePath: String,
): Boolean {
    if (basePath.isEmpty()) return true
    val path = url.encodedPath
    return path == basePath || path.startsWith("$basePath/")
}
