package app.akaread.network.proxy

import app.akaread.network.dns.parseNumericIpLiteral
import app.akaread.network.safeTopPrivateDomainForHost
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

@Serializable
enum class ProxyType {
    DIRECT,
    HTTP,
    SOCKS5,
}

@Serializable
data class ProxyEndpoint(
    val type: ProxyType = ProxyType.DIRECT,
    val host: String = "",
    val port: Int = 0,
    val credentialId: String? = null,
) {
    val isActive: Boolean
        get() = type != ProxyType.DIRECT && host.isNotBlank() && port in 1..65535
}

@Serializable
enum class SourceProxyMode {
    INHERIT_GLOBAL,
    DIRECT,
    CUSTOM,
}

@Serializable
data class SourceProxyOverride(
    val mode: SourceProxyMode = SourceProxyMode.INHERIT_GLOBAL,
    val endpoint: ProxyEndpoint? = null,
)

data class ProxyCredentials(
    val username: String,
    val password: String,
) {
    val isPresent: Boolean
        get() = username.isNotEmpty() || password.isNotEmpty()
}

data class ResolvedProxy(
    val endpoint: ProxyEndpoint,
    val credentials: ProxyCredentials? = null,
) {
    val isDirect: Boolean
        get() = !endpoint.isActive

    val requiresAuth: Boolean
        get() = credentials != null && credentials.isPresent

    companion object {
        val DIRECT = ResolvedProxy(ProxyEndpoint(ProxyType.DIRECT), null)
    }
}

object ProxyEndpointValidator {
    fun validate(
        type: ProxyType,
        rawHost: String,
        port: Int,
    ): ProxyEndpoint? {
        if (type == ProxyType.DIRECT) return ProxyEndpoint(ProxyType.DIRECT)
        val host = rawHost.trim().removePrefix("[").removeSuffix("]")
        if (host.isEmpty() || host.any { it.isWhitespace() || it == '/' || it == '@' || it == '\\' }) return null
        if (port !in 1..65535) return null
        val isIp = parseNumericIpLiteral(host) != null
        val isDomain = "http://$host:$port/".toHttpUrlOrNull() != null
        if (!isIp && !isDomain) return null
        return ProxyEndpoint(type = type, host = host, port = port)
    }
}

class ProxyRuleResolver(
    private val credentialsProvider: (String) -> ProxyCredentials? = { null },
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    private data class Snapshot(
        val global: ProxyEndpoint = ProxyEndpoint(ProxyType.DIRECT),
        val sourceOverrides: Map<Long, SourceProxyOverride> = emptyMap(),
        val bypassPatterns: List<String> = emptyList(),
        val bypassPrivateNetworks: Boolean = true,
        val hostToSourceId: Map<String, Long> = emptyMap(),
        val topDomainToSourceId: Map<String, Long> = emptyMap(),
    )

    private val mutationLock = Any()
    private val snapshot = AtomicReference(Snapshot())

    @Volatile
    private var globalEndpoint: ProxyEndpoint = ProxyEndpoint(ProxyType.DIRECT)

    @Volatile
    private var sourceOverrides: Map<Long, SourceProxyOverride> = emptyMap()

    @Volatile
    private var bypassPatterns: List<String> = emptyList()

    @Volatile
    private var bypassPrivateNetworks: Boolean = true

    @Volatile
    private var sourceHosts: Map<Long, Set<String>> = emptyMap()

    private var pendingSourceUrls: Map<Long, Collection<String>>? = null
    private var sourceHostsProvider: (() -> Map<Long, Collection<String>>)? = null
    private var sourceHostsLoaded: Boolean = false

    fun updateGlobal(endpoint: ProxyEndpoint?) {
        synchronized(mutationLock) {
            globalEndpoint = endpoint?.takeIf { it.isActive } ?: ProxyEndpoint(ProxyType.DIRECT)
            rebuildLocked()
        }
    }

    fun updateGlobalJson(encoded: String) {
        val parsed =
            encoded
                .takeIf { it.isNotBlank() }
                ?.let { runCatching { json.decodeFromString<ProxyEndpoint>(it) }.getOrNull() }
        updateGlobal(parsed)
    }

    fun encodeGlobal(endpoint: ProxyEndpoint?): String =
        if (endpoint == null || !endpoint.isActive) "" else json.encodeToString(endpoint)

    fun updateSourceOverrides(overrides: Map<Long, SourceProxyOverride>) {
        synchronized(mutationLock) {
            sourceOverrides = overrides.toMap()
            rebuildLocked()
        }
    }

    fun updateSourceOverridesJson(encoded: String) {
        updateSourceOverrides(decodeSourceOverrides(encoded))
    }

    fun decodeSourceOverrides(encoded: String): Map<Long, SourceProxyOverride> {
        if (encoded.isBlank()) return emptyMap()
        return runCatching {
            json
                .decodeFromString<Map<String, SourceProxyOverride>>(encoded)
                .mapNotNull { (k, v) -> k.toLongOrNull()?.let { it to v } }
                .toMap()
        }.getOrDefault(emptyMap())
    }

    fun encodeSourceOverrides(overrides: Map<Long, SourceProxyOverride>): String {
        val filtered =
            overrides
                .filterValues { it.mode != SourceProxyMode.INHERIT_GLOBAL }
                .mapKeys { it.key.toString() }
        return if (filtered.isEmpty()) "" else json.encodeToString(filtered)
    }

    fun updateBypassHosts(
        rawList: String,
        bypassPrivate: Boolean = true,
    ) {
        val parsed =
            rawList
                .split(',', '\n', '\r', ';')
                .map { it.trim().lowercase(Locale.ROOT) }
                .filter { it.isNotEmpty() }
        synchronized(mutationLock) {
            bypassPatterns = parsed
            bypassPrivateNetworks = bypassPrivate
            rebuildLocked()
        }
    }

    fun registerSourceHostsProvider(provider: () -> Map<Long, Collection<String>>) {
        synchronized(mutationLock) {
            sourceHostsProvider = provider
            pendingSourceUrls = null
            sourceHostsLoaded = false
            if (hasAnyActiveProxyLocked()) {
                rebuildLocked()
            }
        }
    }

    fun invalidateSourceHosts() {
        synchronized(mutationLock) {
            pendingSourceUrls = null
            sourceHostsLoaded = false
            if (hasAnyActiveProxyLocked()) {
                rebuildLocked()
            }
        }
    }

    fun updateSourceHosts(sourceIdToUrls: Map<Long, Collection<String>>) {
        synchronized(mutationLock) {
            if (!hasAnyActiveProxyLocked()) {
                pendingSourceUrls = sourceIdToUrls.mapValues { (_, urls) -> urls.toList() }
                sourceHosts = emptyMap()
                sourceHostsLoaded = false
                return
            }
            pendingSourceUrls = null
            sourceHosts = parseSourceHosts(sourceIdToUrls)
            sourceHostsLoaded = true
            rebuildLocked()
        }
    }

    fun currentGlobal(): ProxyEndpoint = snapshot.get().global

    fun overrideForSource(sourceId: Long): SourceProxyOverride =
        snapshot.get().sourceOverrides[sourceId] ?: SourceProxyOverride(SourceProxyMode.INHERIT_GLOBAL)

    fun hasAnyActiveProxy(): Boolean {
        val current = snapshot.get()
        if (current.global.isActive) return true
        return current.sourceOverrides.values.any { it.mode == SourceProxyMode.CUSTOM && it.endpoint?.isActive == true }
    }

    fun resolveForHost(
        host: String,
        explicitSourceId: Long? = null,
    ): ResolvedProxy {
        val current = snapshot.get()
        val normalizedHost = host.trim().removePrefix("[").removeSuffix("]").lowercase(Locale.ROOT)
        if (normalizedHost.isEmpty()) return ResolvedProxy.DIRECT
        if (isBypassed(normalizedHost, current)) return ResolvedProxy.DIRECT

        val sourceId =
            explicitSourceId
                ?: current.hostToSourceId[normalizedHost]
                ?: topPrivateDomainForHost(normalizedHost)?.let { current.topDomainToSourceId[it] }

        if (sourceId != null) {
            val override = current.sourceOverrides[sourceId]
            if (override != null) {
                return when (override.mode) {
                    SourceProxyMode.DIRECT -> ResolvedProxy.DIRECT
                    SourceProxyMode.CUSTOM -> toResolvedProxy(override.endpoint)
                    SourceProxyMode.INHERIT_GLOBAL -> toResolvedProxy(current.global)
                }
            }
        }
        return toResolvedProxy(current.global)
    }

    fun resolveForUrl(
        url: HttpUrl,
        explicitSourceId: Long? = null,
    ): ResolvedProxy = resolveForHost(url.host, explicitSourceId)

    private fun toResolvedProxy(endpoint: ProxyEndpoint?): ResolvedProxy {
        if (endpoint == null || !endpoint.isActive) return ResolvedProxy.DIRECT
        val creds = endpoint.credentialId?.let { credentialsProvider(it) }?.takeIf { it.isPresent }
        return ResolvedProxy(endpoint, creds)
    }

    private fun isBypassed(
        host: String,
        current: Snapshot,
    ): Boolean {
        if (host == "localhost" || host == "127.0.0.1" || host == "::1" || host.endsWith(".localhost")) {
            return true
        }
        val numericIp = parseNumericIpLiteral(host)
        if (numericIp != null) {
            if (numericIp.isLoopbackAddress) return true
            if (current.bypassPrivateNetworks && isPrivateOrLocalAddress(numericIp)) return true
        }
        for (pattern in current.bypassPatterns) {
            if (matchesBypassPattern(host, pattern)) return true
        }
        return false
    }

    private fun hasAnyActiveProxyLocked(): Boolean {
        if (globalEndpoint.isActive) return true
        return sourceOverrides.values.any { it.mode == SourceProxyMode.CUSTOM && it.endpoint?.isActive == true }
    }

    private fun parseSourceHosts(sourceIdToUrls: Map<Long, Collection<String>>): Map<Long, Set<String>> =
        sourceIdToUrls.mapValues { (_, urls) ->
            urls
                .mapNotNull { it.toHttpUrlOrNull()?.host?.lowercase(Locale.ROOT) }
                .toSet()
        }

    private fun rebuildLocked() {
        val active = hasAnyActiveProxyLocked()
        if (!active) {
            snapshot.set(
                Snapshot(
                    global = globalEndpoint,
                    sourceOverrides = sourceOverrides,
                    bypassPatterns = bypassPatterns,
                    bypassPrivateNetworks = bypassPrivateNetworks,
                    hostToSourceId = emptyMap(),
                    topDomainToSourceId = emptyMap(),
                ),
            )
            return
        }

        if (!sourceHostsLoaded) {
            val rawUrls = pendingSourceUrls ?: sourceHostsProvider?.invoke()
            if (rawUrls != null) {
                sourceHosts = parseSourceHosts(rawUrls)
                pendingSourceUrls = null
            }
            sourceHostsLoaded = true
        }

        val hostMap = LinkedHashMap<String, Long>()
        val topDomainCounts = LinkedHashMap<String, Int>()
        val topDomainMap = LinkedHashMap<String, Long>()

        for ((sourceId, hosts) in sourceHosts) {
            for (h in hosts) {
                hostMap.putIfAbsent(h, sourceId)
                val top = topPrivateDomainForHost(h) ?: continue
                topDomainCounts[top] = (topDomainCounts[top] ?: 0) + 1
                topDomainMap[top] = sourceId
            }
        }
        val uniqueTopDomains = topDomainMap.filterKeys { topDomainCounts[it] == 1 }

        snapshot.set(
            Snapshot(
                global = globalEndpoint,
                sourceOverrides = sourceOverrides,
                bypassPatterns = bypassPatterns,
                bypassPrivateNetworks = bypassPrivateNetworks,
                hostToSourceId = hostMap,
                topDomainToSourceId = uniqueTopDomains,
            ),
        )
    }

    companion object {
        const val GLOBAL_CREDENTIAL_ID = "global"

        fun sourceCredentialId(sourceId: Long): String = "source_$sourceId"

        internal fun matchesBypassPattern(
            host: String,
            rawPattern: String,
        ): Boolean {
            val pattern = rawPattern.trim().lowercase(Locale.ROOT)
            if (pattern.isEmpty()) return false
            if (pattern == host) return true
            if (pattern.startsWith("*.")) {
                val suffix = pattern.removePrefix("*.")
                return host == suffix || host.endsWith(".$suffix")
            }
            if (pattern.startsWith(".")) {
                val suffix = pattern.removePrefix(".")
                return host == suffix || host.endsWith(".$suffix")
            }
            if (pattern.endsWith(".*")) {
                val prefix = pattern.removeSuffix("*")
                return host.startsWith(prefix)
            }
            return false
        }

        private fun topPrivateDomainForHost(host: String): String? = safeTopPrivateDomainForHost(host)

        private fun isPrivateOrLocalAddress(address: InetAddress): Boolean {
            if (address.isAnyLocalAddress || address.isLinkLocalAddress || address.isSiteLocalAddress) {
                return true
            }
            if (address is Inet4Address) {
                val b = address.address
                val first = b[0].toInt() and 0xFF
                val second = b[1].toInt() and 0xFF
                // RFC 6598 carrier-grade NAT 100.64.0.0/10
                if (first == 100 && second in 64..127) return true
            } else if (address is Inet6Address) {
                val first = address.address[0].toInt() and 0xFF
                // RFC 4193 unique local fc00::/7
                if ((first and 0xFE) == 0xFC) return true
            }
            return false
        }
    }
}
