package app.akaread.network

import android.os.Build
import app.akaread.network.dns.CustomHostsDns
import app.akaread.network.dns.CustomHostsTable
import app.akaread.network.dns.parseNumericIpLiteral
import okhttp3.Dns
import okhttp3.DnsCache
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.android.AndroidDns
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

const val PREF_DOH_CLOUDFLARE = 1
const val PREF_DOH_GOOGLE = 2
const val PREF_DOH_ADGUARD = 3
const val PREF_DOH_QUAD9 = 4
const val PREF_DOH_ALIDNS = 5
const val PREF_DOH_DNSPOD = 6
const val PREF_DOH_360 = 7
const val PREF_DOH_QUAD101 = 8
// ID 9 (Mullvad) was retired after Mullvad shut down its public DoH service on 2026-11-02.
const val PREF_DOH_CONTROLD = 10
const val PREF_DOH_NJALLA = 11
const val PREF_DOH_SHECAN = 12
const val PREF_DOH_CUSTOM = 13

data class DohProviderSpec(
    val id: Int,
    val url: String,
    val bootstrapHosts: List<String>,
)

data class DohConfig(
    val providerId: Int = -1,
    val customUrl: String = "",
    val customBootstrapIps: String = "",
    val enableEch: Boolean = true,
)

val DOH_PROVIDERS: List<DohProviderSpec> =
    listOf(
        DohProviderSpec(
            id = PREF_DOH_CLOUDFLARE,
            url = "https://cloudflare-dns.com/dns-query",
            bootstrapHosts =
                listOf(
                    "162.159.36.1",
                    "162.159.46.1",
                    "1.1.1.1",
                    "1.0.0.1",
                    "162.159.132.53",
                    "2606:4700:4700::1111",
                    "2606:4700:4700::1001",
                    "2606:4700:4700::0064",
                    "2606:4700:4700::6400",
                ),
        ),
        DohProviderSpec(
            id = PREF_DOH_GOOGLE,
            url = "https://dns.google/dns-query",
            bootstrapHosts =
                listOf(
                    "8.8.4.4",
                    "8.8.8.8",
                    "2001:4860:4860::8888",
                    "2001:4860:4860::8844",
                ),
        ),
        // AdGuard "Unfiltered" avoids blacklisting sites.
        DohProviderSpec(
            id = PREF_DOH_ADGUARD,
            url = "https://dns-unfiltered.adguard.com/dns-query",
            bootstrapHosts =
                listOf(
                    "94.140.14.140",
                    "94.140.14.141",
                    "2a10:50c0::1:ff",
                    "2a10:50c0::2:ff",
                ),
        ),
        DohProviderSpec(
            id = PREF_DOH_QUAD9,
            url = "https://dns.quad9.net/dns-query",
            bootstrapHosts =
                listOf(
                    "9.9.9.9",
                    "149.112.112.112",
                    "2620:fe::fe",
                    "2620:fe::9",
                ),
        ),
        DohProviderSpec(
            id = PREF_DOH_ALIDNS,
            url = "https://dns.alidns.com/dns-query",
            bootstrapHosts =
                listOf(
                    "223.5.5.5",
                    "223.6.6.6",
                    "2400:3200::1",
                    "2400:3200:baba::1",
                ),
        ),
        DohProviderSpec(
            id = PREF_DOH_DNSPOD,
            url = "https://doh.pub/dns-query",
            bootstrapHosts = listOf("1.12.12.12", "120.53.53.53"),
        ),
        DohProviderSpec(
            id = PREF_DOH_360,
            url = "https://doh.360.cn/dns-query",
            bootstrapHosts =
                listOf(
                    "101.226.4.6",
                    "218.30.118.6",
                    "123.125.81.6",
                    "140.207.198.6",
                    "180.163.249.75",
                    "101.199.113.208",
                    "36.99.170.86",
                ),
        ),
        DohProviderSpec(
            id = PREF_DOH_QUAD101,
            url = "https://dns.twnic.tw/dns-query",
            bootstrapHosts =
                listOf(
                    "101.101.101.101",
                    "2001:de4::101",
                    "2001:de4::102",
                ),
        ),
        DohProviderSpec(
            id = PREF_DOH_CONTROLD,
            url = "https://freedns.controld.com/p0",
            bootstrapHosts =
                listOf(
                    "76.76.2.0",
                    "76.76.10.0",
                    "2606:1a40::",
                    "2606:1a40:1::",
                ),
        ),
        DohProviderSpec(
            id = PREF_DOH_NJALLA,
            url = "https://dns.njal.la/dns-query",
            bootstrapHosts = listOf("95.215.19.53", "2001:67c:2354:2::53"),
        ),
        DohProviderSpec(
            id = PREF_DOH_SHECAN,
            url = "https://free.shecan.ir/dns-query",
            bootstrapHosts = listOf("178.22.122.100", "185.51.200.2"),
        ),
    )

fun dohProviderSpec(providerId: Int): DohProviderSpec? = DOH_PROVIDERS.firstOrNull { it.id == providerId }

fun parseCustomDohUrl(value: String): HttpUrl? {
    val trimmed = value.trim()
    if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() || it == '\\' }) return null
    val url = trimmed.toHttpUrlOrNull() ?: return null
    if (!url.isHttps) return null
    if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
    if (url.host.isBlank()) return null
    return url
}

fun parseCustomDohBootstrapIps(value: String): List<InetAddress>? {
    val tokens =
        value
            .split(',', '\n', '\r', ' ', '\t')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return emptyList()
    val parsed = tokens.mapNotNull(::parseNumericIpLiteral)
    return if (parsed.size == tokens.size) parsed else null
}

fun OkHttpClient.Builder.withDoh(
    providerId: Int,
    connectTimeoutMillis: Long = 30_000L,
    readTimeoutMillis: Long = 30_000L,
    writeTimeoutMillis: Long = 30_000L,
    callTimeoutMillis: Long = 120_000L,
): OkHttpClient.Builder =
    withDoh(
        config = DohConfig(providerId = providerId),
        connectTimeoutMillis = connectTimeoutMillis,
        readTimeoutMillis = readTimeoutMillis,
        writeTimeoutMillis = writeTimeoutMillis,
        callTimeoutMillis = callTimeoutMillis,
    )

fun OkHttpClient.Builder.withDoh(
    config: DohConfig,
    customHostsProvider: (() -> CustomHostsTable)? = null,
    dnsCache: DnsCache = DnsCache(),
    androidDnsFactory: ((DnsCache, Boolean) -> Dns)? = null,
    connectTimeoutMillis: Long = 30_000L,
    readTimeoutMillis: Long = 30_000L,
    writeTimeoutMillis: Long = 30_000L,
    callTimeoutMillis: Long = 120_000L,
): OkHttpClient.Builder =
    dns(
        resolveNetworkDns(
            config = config,
            connectTimeoutMillis = connectTimeoutMillis,
            readTimeoutMillis = readTimeoutMillis,
            writeTimeoutMillis = writeTimeoutMillis,
            callTimeoutMillis = callTimeoutMillis,
            customHostsProvider = customHostsProvider,
            dnsCache = dnsCache,
            androidDnsFactory = androidDnsFactory,
        ),
    )

fun resolveNetworkDns(
    config: DohConfig,
    connectTimeoutMillis: Long = 30_000L,
    readTimeoutMillis: Long = 30_000L,
    writeTimeoutMillis: Long = 30_000L,
    callTimeoutMillis: Long = 120_000L,
    customHostsProvider: (() -> CustomHostsTable)? = null,
    dnsCache: DnsCache = DnsCache(),
    androidDnsFactory: ((DnsCache, Boolean) -> Dns)? = null,
): Dns {
    val baseDns =
        when (config.providerId) {
            PREF_DOH_CUSTOM -> {
                val customUrl = parseCustomDohUrl(config.customUrl)
                val bootstrapIps = parseCustomDohBootstrapIps(config.customBootstrapIps)
                if (customUrl == null || bootstrapIps == null) {
                    FailingDns("Invalid custom DNS over HTTPS configuration")
                } else {
                    val bootstrapClient =
                        createDohBootstrapClient(
                            connectTimeoutMillis = connectTimeoutMillis,
                            readTimeoutMillis = readTimeoutMillis,
                            writeTimeoutMillis = writeTimeoutMillis,
                            callTimeoutMillis = callTimeoutMillis,
                        )
                    DnsOverHttps
                        .Builder()
                        .client(bootstrapClient)
                        .url(customUrl)
                        .cache(dnsCache)
                        .includeServiceMetadata(config.enableEch)
                        .apply {
                            if (bootstrapIps.isNotEmpty()) {
                                bootstrapDnsHosts(bootstrapIps)
                            }
                        }.build()
                }
            }
            else -> {
                val spec = dohProviderSpec(config.providerId)
                if (spec != null) {
                    val bootstrapClient =
                        createDohBootstrapClient(
                            connectTimeoutMillis = connectTimeoutMillis,
                            readTimeoutMillis = readTimeoutMillis,
                            writeTimeoutMillis = writeTimeoutMillis,
                            callTimeoutMillis = callTimeoutMillis,
                        )
                    DnsOverHttps
                        .Builder()
                        .client(bootstrapClient)
                        .url(spec.url.toHttpUrl())
                        .cache(dnsCache)
                        .includeServiceMetadata(config.enableEch)
                        .bootstrapDnsHosts(spec.bootstrapHosts.map(InetAddress::getByName))
                        .build()
                } else {
                    createPlatformDns(
                        dnsCache = dnsCache,
                        enableEch = config.enableEch,
                        androidDnsFactory = androidDnsFactory,
                    )
                }
            }
        }
    return if (customHostsProvider != null) {
        CustomHostsDns(baseDns, customHostsProvider)
    } else {
        baseDns
    }
}

internal fun createPlatformDns(
    dnsCache: DnsCache,
    enableEch: Boolean,
    androidDnsFactory: ((DnsCache, Boolean) -> Dns)? = null,
): Dns {
    if (androidDnsFactory != null) {
        return androidDnsFactory(dnsCache, enableEch)
    }
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        runCatching {
            AndroidDns(
                dnsCache = dnsCache,
                includeServiceMetadata = enableEch,
            )
        }.getOrElse { Dns.SYSTEM }
    } else {
        Dns.SYSTEM
    }
}

private fun createDohBootstrapClient(
    connectTimeoutMillis: Long,
    readTimeoutMillis: Long,
    writeTimeoutMillis: Long,
    callTimeoutMillis: Long,
): OkHttpClient =
    OkHttpClient
        .Builder()
        .connectTimeout(connectTimeoutMillis, TimeUnit.MILLISECONDS)
        .readTimeout(readTimeoutMillis, TimeUnit.MILLISECONDS)
        .writeTimeout(writeTimeoutMillis, TimeUnit.MILLISECONDS)
        .callTimeout(callTimeoutMillis, TimeUnit.MILLISECONDS)
        .build()

internal class FailingDns(
    private val reason: String,
) : Dns {
    override fun lookup(hostname: String): List<InetAddress> = throw UnknownHostException("$reason ($hostname)")

    override fun newCall(request: Dns.Request): Dns.Call =
        object : Dns.Call {
            private val canceled = AtomicBoolean(false)

            override val request: Dns.Request = request

            override fun enqueue(callback: Dns.Callback) {
                if (canceled.get()) return
                callback.onFailure(this, UnknownHostException("$reason (${request.hostname})"))
            }

            override fun cancel() {
                canceled.set(true)
            }

            override fun isCanceled(): Boolean = canceled.get()
        }
}
