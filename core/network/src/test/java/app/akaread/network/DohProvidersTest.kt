package app.akaread.network

import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicReference

class DohProvidersTest {
    @Test
    fun allCompatibilityProviderIdsResolveToDistinctHttpsEndpointsWithBootstrapIps() {
        val expectedIds =
            listOf(
                PREF_DOH_CLOUDFLARE,
                PREF_DOH_GOOGLE,
                PREF_DOH_ADGUARD,
                PREF_DOH_QUAD9,
                PREF_DOH_ALIDNS,
                PREF_DOH_DNSPOD,
                PREF_DOH_360,
                PREF_DOH_QUAD101,
                PREF_DOH_CONTROLD,
                PREF_DOH_NJALLA,
                PREF_DOH_SHECAN,
            )

        assertEquals(expectedIds, DOH_PROVIDERS.map { it.id })
        assertEquals(expectedIds.size, DOH_PROVIDERS.map { it.url }.toSet().size)
        for (id in expectedIds) {
            val spec = requireNotNull(dohProviderSpec(id)) { "Missing spec for $id" }
            assertEquals("https", spec.url.toHttpUrl().scheme)
            assertTrue("Empty bootstrapHosts for $id", spec.bootstrapHosts.isNotEmpty())
            spec.bootstrapHosts.forEach(InetAddress::getByName)
        }
        assertNull(dohProviderSpec(-1))
        assertNull(dohProviderSpec(9))
        assertNull(dohProviderSpec(PREF_DOH_CUSTOM))
        assertNull(dohProviderSpec(999))
    }

    @Test
    fun customDohValidatesHttpsFailsClosedOnInvalidUrlAndWiresEchFlag() {
        assertNotNull(parseCustomDohUrl("https://dns.nextdns.io/abc123"))
        assertNull(parseCustomDohUrl("http://dns.example.com/dns-query"))
        assertNull(parseCustomDohUrl("https://user:pass@dns.example.com/dns-query"))
        assertNull(parseCustomDohUrl("not a url"))
        assertNull(parseCustomDohUrl(""))

        assertEquals(2, parseCustomDohBootstrapIps("1.1.1.1, 2606:4700:4700::1111")?.size)
        assertNull(parseCustomDohBootstrapIps("dns.google"))

        val validClient =
            OkHttpClient
                .Builder()
                .withDoh(
                    DohConfig(
                        providerId = PREF_DOH_CUSTOM,
                        customUrl = "https://dns.nextdns.io/profile",
                        customBootstrapIps = "45.90.28.0",
                        enableEch = true,
                    ),
                ).build()
        val doh = validClient.dns as DnsOverHttps
        assertEquals("https://dns.nextdns.io/profile", doh.url.toString())
        assertTrue(doh.includeServiceMetadata)

        val echDisabledClient =
            OkHttpClient
                .Builder()
                .withDoh(
                    DohConfig(
                        providerId = PREF_DOH_CLOUDFLARE,
                        enableEch = false,
                    ),
                ).build()
        assertFalse((echDisabledClient.dns as DnsOverHttps).includeServiceMetadata)

        val invalidDns =
            resolveNetworkDns(
                DohConfig(providerId = PREF_DOH_CUSTOM, customUrl = "http://insecure.example/dns-query"),
            )
        assertThrows(UnknownHostException::class.java) {
            invalidDns.lookup("example.com")
        }
        val asyncError = AtomicReference<IOException>()
        invalidDns.newCall(Dns.Request("example.com", 443)).enqueue(
            object : Dns.Callback {
                override fun onRecords(
                    call: Dns.Call,
                    complete: Boolean,
                    records: List<Dns.Record>,
                ) = throw AssertionError("Expected failure")

                override fun onFailure(
                    call: Dns.Call,
                    e: IOException,
                ) {
                    asyncError.set(e)
                }
            },
        )
        assertTrue(asyncError.get() is UnknownHostException)
    }

    @Test
    fun disabledDohDelegatesToAndroidDnsFactoryWithEchFlag() {
        var capturedEch: Boolean? = null
        val sentinelDns = Dns { emptyList() }
        val resolved =
            resolveNetworkDns(
                config = DohConfig(providerId = -1, enableEch = true),
                androidDnsFactory = { _, ech ->
                    capturedEch = ech
                    sentinelDns
                },
            )
        assertEquals(sentinelDns, resolved)
        assertEquals(true, capturedEch)
    }

    @Test
    fun withDohPropagatesExplicitTimeoutsToBootstrapClientWithoutPrematureBuild() {
        val client =
            OkHttpClient
                .Builder()
                .withDoh(
                    config = DohConfig(providerId = PREF_DOH_CLOUDFLARE),
                    connectTimeoutMillis = 12_345L,
                    readTimeoutMillis = 23_456L,
                    writeTimeoutMillis = 34_567L,
                    callTimeoutMillis = 45_678L,
                ).build()
        val doh = client.dns as DnsOverHttps
        assertEquals(12_345, doh.client.connectTimeoutMillis)
        assertEquals(23_456, doh.client.readTimeoutMillis)
        assertEquals(34_567, doh.client.writeTimeoutMillis)
        assertEquals(45_678, doh.client.callTimeoutMillis)
    }
}
