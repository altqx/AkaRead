package app.akaread.network

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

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
        assertNull(dohProviderSpec(999))
        val client = OkHttpClient.Builder().withDoh(-1).build()
        assertEquals(okhttp3.Dns.SYSTEM, client.dns)
        assertEquals(okhttp3.Dns.SYSTEM, OkHttpClient.Builder().withDoh(9).build().dns)
    }
}
