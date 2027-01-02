package app.akaread.source.selfhosted

import app.akaread.data.preference.PreferenceStore
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Credentials
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.net.URI
import java.net.URLDecoder
import java.util.Locale
import java.util.UUID

@Serializable
enum class SelfHostedServerType {
    KOMGA,
    KAVITA,
    SUWAYOMI,
    OPDS,
    WEBDAV,
}

@Serializable
data class BaseUrlRemapRule(
    val fromPrefix: String,
    val toPrefix: String,
)

@Serializable
data class SelfHostedServerConfig(
    val id: String = UUID.randomUUID().toString(),
    val type: SelfHostedServerType,
    val name: String,
    val baseUrl: String,
    val username: String = "",
    val password: String = "",
    val authToken: String = "",
    val cfAccessClientId: String = "",
    val cfAccessClientSecret: String = "",
    val baseUrlRemaps: List<BaseUrlRemapRule> = emptyList(),
    val enabled: Boolean = true,
    val lang: String = "all",
) {
    fun normalizedBaseUrl(): String = baseUrl.trim().trimEnd('/')

    fun buildHeaders(extra: Map<String, String> = emptyMap()): Headers {
        val builder = Headers.Builder()
        if (authToken.isNotBlank()) {
            builder.add(HEADER_X_AUTH_TOKEN, authToken.trim())
        } else if (username.isNotBlank()) {
            builder.add("Authorization", Credentials.basic(username, password))
        }
        if (cfAccessClientId.isNotBlank()) {
            builder.add(HEADER_CF_ACCESS_CLIENT_ID, cfAccessClientId.trim())
        }
        if (cfAccessClientSecret.isNotBlank()) {
            builder.add(HEADER_CF_ACCESS_CLIENT_SECRET, cfAccessClientSecret.trim())
        }
        for ((k, v) in extra) {
            builder.set(k, v)
        }
        return builder.build()
    }

    fun remapUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return trimmed

        for (rule in baseUrlRemaps) {
            val from = rule.fromPrefix.trim().trimEnd('/')
            val to = rule.toPrefix.trim().trimEnd('/')
            if (from.isNotEmpty() && trimmed.startsWith(from, ignoreCase = true)) {
                return to + trimmed.substring(from.length)
            }
        }

        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            return trimmed
        }
        val base = normalizedBaseUrl()
        if (base.isEmpty()) return trimmed
        return if (trimmed.startsWith("/")) "$base$trimmed" else "$base/$trimmed"
    }

    companion object {
        const val HEADER_X_AUTH_TOKEN = "X-Auth-Token"
        const val HEADER_CF_ACCESS_CLIENT_ID = "CF-Access-Client-Id"
        const val HEADER_CF_ACCESS_CLIENT_SECRET = "CF-Access-Client-Secret"
    }
}

object SelfHostedQrParser {
    private val defaultJson =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    fun parse(
        payload: String,
        json: Json = defaultJson,
    ): SelfHostedServerConfig? {
        val trimmed = payload.trim()
        if (trimmed.isEmpty()) return null
        return when {
            trimmed.startsWith("{") -> parseJsonPayload(trimmed, json)
            trimmed.startsWith("akaread://", ignoreCase = true) -> parseUriPayload(trimmed)
            trimmed.contains("/api/opds/", ignoreCase = true) -> parseKavitaOpdsUrl(trimmed)
            else -> null
        }
    }

    private fun parseJsonPayload(
        raw: String,
        json: Json,
    ): SelfHostedServerConfig? {
        val obj = runCatching { json.decodeFromString<JsonObject>(raw) }.getOrNull() ?: return null
        val typeRaw = obj["type"]?.jsonPrimitive?.content ?: return null
        val type = parseServerType(typeRaw) ?: return null
        val url = (obj["baseUrl"] ?: obj["url"])?.jsonPrimitive?.content?.trim().orEmpty()
        if (url.isEmpty()) return null
        val name =
            obj["name"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
                ?: defaultNameFor(type)
        val remapFrom = obj["remapFrom"]?.jsonPrimitive?.content?.trim().orEmpty()
        val remapTo = obj["remapTo"]?.jsonPrimitive?.content?.trim().orEmpty()
        val remaps =
            if (remapFrom.isNotEmpty() && remapTo.isNotEmpty()) {
                listOf(BaseUrlRemapRule(remapFrom, remapTo))
            } else {
                emptyList()
            }
        return SelfHostedServerConfig(
            id = obj["id"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
            type = type,
            name = name,
            baseUrl = url.trimEnd('/'),
            username = obj["username"]?.jsonPrimitive?.content.orEmpty(),
            password = obj["password"]?.jsonPrimitive?.content.orEmpty(),
            authToken = (obj["authToken"] ?: obj["token"] ?: obj["apiKey"])?.jsonPrimitive?.content.orEmpty(),
            cfAccessClientId = (obj["cfAccessClientId"] ?: obj["cfClientId"])?.jsonPrimitive?.content.orEmpty(),
            cfAccessClientSecret = (obj["cfAccessClientSecret"] ?: obj["cfClientSecret"])?.jsonPrimitive?.content.orEmpty(),
            baseUrlRemaps = remaps,
        )
    }

    private fun parseUriPayload(raw: String): SelfHostedServerConfig? {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        val params = parseQueryParams(uri.rawQuery.orEmpty())
        val type = parseServerType(params["type"] ?: uri.host) ?: return null
        val url = (params["url"] ?: params["baseUrl"]).orEmpty().trim()
        if (url.isEmpty()) return null
        val name = params["name"]?.takeIf { it.isNotBlank() } ?: defaultNameFor(type)
        val remapFrom = params["remap_from"] ?: params["remapFrom"].orEmpty()
        val remapTo = params["remap_to"] ?: params["remapTo"].orEmpty()
        val remaps =
            if (remapFrom.isNotBlank() && remapTo.isNotBlank()) {
                listOf(BaseUrlRemapRule(remapFrom, remapTo))
            } else {
                emptyList()
            }
        return SelfHostedServerConfig(
            id = params["id"]?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
            type = type,
            name = name,
            baseUrl = url.trimEnd('/'),
            username = params["username"].orEmpty(),
            password = params["password"].orEmpty(),
            authToken = (params["token"] ?: params["authToken"] ?: params["apiKey"]).orEmpty(),
            cfAccessClientId = (params["cf_id"] ?: params["cfClientId"]).orEmpty(),
            cfAccessClientSecret = (params["cf_secret"] ?: params["cfClientSecret"]).orEmpty(),
            baseUrlRemaps = remaps,
        )
    }

    private fun parseKavitaOpdsUrl(raw: String): SelfHostedServerConfig? {
        val idx = raw.indexOf("/api/opds/", ignoreCase = true)
        if (idx <= 0) return null
        val base = raw.substring(0, idx).trimEnd('/')
        val token = raw.substring(idx + "/api/opds/".length).substringBefore('/').substringBefore('?').trim()
        if (token.isEmpty()) return null
        return SelfHostedServerConfig(
            type = SelfHostedServerType.KAVITA,
            name = "Kavita",
            baseUrl = base,
            authToken = token,
        )
    }

    private fun parseServerType(raw: String?): SelfHostedServerType? =
        when (raw?.trim()?.lowercase(Locale.ROOT)) {
            "komga" -> SelfHostedServerType.KOMGA
            "kavita" -> SelfHostedServerType.KAVITA
            "suwayomi", "tachidesk" -> SelfHostedServerType.SUWAYOMI
            "opds", "opds-pse", "opds2" -> SelfHostedServerType.OPDS
            "webdav", "dav" -> SelfHostedServerType.WEBDAV
            else -> null
        }

    private fun defaultNameFor(type: SelfHostedServerType): String =
        when (type) {
            SelfHostedServerType.KOMGA -> "Komga"
            SelfHostedServerType.KAVITA -> "Kavita"
            SelfHostedServerType.SUWAYOMI -> "Suwayomi"
            SelfHostedServerType.OPDS -> "OPDS"
            SelfHostedServerType.WEBDAV -> "WebDAV"
        }

    private fun parseQueryParams(rawQuery: String): Map<String, String> {
        if (rawQuery.isEmpty()) return emptyMap()
        val result = linkedMapOf<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val eqIdx = pair.indexOf('=')
            val key = if (eqIdx >= 0) pair.substring(0, eqIdx) else pair
            val value = if (eqIdx >= 0) pair.substring(eqIdx + 1) else ""
            result[decode(key)] = decode(value)
        }
        return result
    }

    private fun decode(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
}

class SelfHostedServerStore(
    preferenceStore: PreferenceStore,
    private val json: Json = DEFAULT_JSON,
) {
    private val serversPref =
        preferenceStore.getObject(
            key = KEY_SELF_HOSTED_SERVERS,
            defaultValue = emptyList<SelfHostedServerConfig>(),
            serializer = { list -> json.encodeToString(list) },
            deserializer = { raw ->
                runCatching { json.decodeFromString<List<SelfHostedServerConfig>>(raw) }.getOrDefault(emptyList())
            },
        )

    private val _serversFlow = MutableStateFlow(serversPref.get())
    val serversFlow: StateFlow<List<SelfHostedServerConfig>> = _serversFlow.asStateFlow()

    fun getServers(): List<SelfHostedServerConfig> = serversPref.get()

    fun getEnabledSources(client: OkHttpClient? = null): List<HttpSource> =
        getServers()
            .filter { it.enabled && it.baseUrl.isNotBlank() }
            .mapNotNull { createBuiltInSource(it, client, json) }

    fun upsertServer(config: SelfHostedServerConfig): SelfHostedServerConfig {
        val updated = getServers().filterNot { it.id == config.id } + config
        serversPref.set(updated)
        _serversFlow.value = updated
        return config
    }

    fun removeServer(id: String) {
        val updated = getServers().filterNot { it.id == id }
        serversPref.set(updated)
        _serversFlow.value = updated
    }

    companion object {
        val KEY_SELF_HOSTED_SERVERS = app.akaread.data.preference.Preference.privateKey("self_hosted_servers")
        private val DEFAULT_JSON =
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }

        fun createBuiltInSource(
            config: SelfHostedServerConfig,
            client: OkHttpClient? = null,
            json: Json = DEFAULT_JSON,
        ): HttpSource? =
            when (config.type) {
                SelfHostedServerType.KOMGA -> KomgaBuiltInSource(config, client, json)
                SelfHostedServerType.KAVITA -> KavitaBuiltInSource(config, client, json)
                SelfHostedServerType.SUWAYOMI -> SuwayomiBuiltInSource(config, client, json)
                SelfHostedServerType.OPDS -> OpdsBuiltInSource(config, client, json)
                SelfHostedServerType.WEBDAV -> WebDavBuiltInSource(config, client, json = json)
            }
    }
}

abstract class BaseSelfHostedHttpSource(
    val config: SelfHostedServerConfig,
    private val customClient: OkHttpClient? = null,
    protected val json: Json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        },
) : HttpSource() {
    override val name: String = config.name
    override val baseUrl: String = config.normalizedBaseUrl()
    override val lang: String = config.lang
    override val supportsLatest: Boolean = true

    override val id: Long by lazy {
        generateId("selfhosted:${config.type.name.lowercase(Locale.ROOT)}:${config.id}", lang, versionId)
    }

    override val client: OkHttpClient by lazy {
        (customClient ?: super.client)
            .newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    override fun headersBuilder(): Headers.Builder {
        val builder = Headers.Builder()
        val ua =
            if (customClient != null) {
                "AkaRead/SelfHosted"
            } else {
                runCatching { network.defaultUserAgent }.getOrDefault("AkaRead/SelfHosted")
            }
        builder.add("User-Agent", ua)
        val configHeaders = config.buildHeaders()
        for (i in 0 until configHeaders.size) {
            builder.set(configHeaders.name(i), configHeaders.value(i))
        }
        return builder
    }

    fun headersForUrl(targetUrl: String): Headers {
        val baseParsed = baseUrl.toHttpUrlOrNull()
        val targetParsed = targetUrl.toHttpUrlOrNull()
        val sameOrigin =
            baseParsed != null &&
                targetParsed != null &&
                baseParsed.scheme.equals(targetParsed.scheme, ignoreCase = true) &&
                baseParsed.host.equals(targetParsed.host, ignoreCase = true) &&
                baseParsed.port == targetParsed.port
        if (sameOrigin) return headers
        val filtered = Headers.Builder()
        for (i in 0 until headers.size) {
            val headerName = headers.name(i)
            if (headerName.lowercase(Locale.ROOT) !in SENSITIVE_AUTH_HEADERS) {
                filtered.add(headerName, headers.value(i))
            }
        }
        return filtered.build()
    }

    fun remapUrl(url: String): String = config.remapUrl(url)

    private companion object {
        val SENSITIVE_AUTH_HEADERS =
            setOf(
                "authorization",
                "x-auth-token",
                "cf-access-client-id",
                "cf-access-client-secret",
                "cookie",
            )
    }
}
