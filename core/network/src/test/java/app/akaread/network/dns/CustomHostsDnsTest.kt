package app.akaread.network.dns

import okhttp3.Dns
import okhttp3.Protocol
import okio.ByteString.Companion.encodeUtf8
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean

class CustomHostsDnsTest {
    @Test
    fun parsesHostsAndKeyValueSyntaxWildcardsIpv6AndReportsLineErrors() {
        val input =
            """
            # comment line
            1.2.3.4 example.com www.example.com # trailing comment
            2001:db8::1 ipv6.example.org
            *.mirror.example = 10.20.30.40, 10.20.30.41
            not-an-ip broken.example
            missing-ip-only
            """.trimIndent()

        val result = CustomHostsParser.parse(input)
        assertEquals(2, result.errors.size)
        assertEquals(5, result.errors[0].lineNumber)
        assertEquals(6, result.errors[1].lineNumber)

        val table = result.table
        assertEquals(listOf("1.2.3.4"), table.resolve("EXAMPLE.COM")?.map { it.hostAddress })
        assertEquals(listOf("1.2.3.4"), table.resolve("www.example.com")?.map { it.hostAddress })
        assertEquals(listOf("2001:db8:0:0:0:0:0:1"), table.resolve("ipv6.example.org")?.map { it.hostAddress })
        assertEquals(listOf("10.20.30.40", "10.20.30.41"), table.resolve("cdn.mirror.example")?.map { it.hostAddress })
        assertNull(table.resolve("unlisted.example.net"))
    }

    @Test
    fun preservesEchServiceMetadataForNonOverriddenHostsAndOverridesOnlyMatchingHosts() {
        val fakeEchConfig = "fake-ech-config-bytes".encodeUtf8()
        val delegateIp = InetAddress.getByAddress(byteArrayOf(93, 184.toByte(), 216.toByte(), 34))
        val delegate =
            object : Dns {
                override fun lookup(hostname: String): List<InetAddress> = listOf(delegateIp)

                override fun newCall(request: Dns.Request): Dns.Call =
                    object : Dns.Call {
                        private val canceled = AtomicBoolean(false)
                        override val request: Dns.Request = request

                        override fun enqueue(callback: Dns.Callback) {
                            callback.onRecords(
                                this,
                                true,
                                listOf(
                                    Dns.Record.IpAddress(request.hostname, delegateIp),
                                    Dns.Record.ServiceMetadata(
                                        hostname = request.hostname,
                                        alpnIds = listOf(Protocol.HTTP_2),
                                        port = 443,
                                        ipAddressHints = listOf(delegateIp),
                                        echConfigList = fakeEchConfig,
                                    ),
                                ),
                            )
                        }

                        override fun cancel() {
                            canceled.set(true)
                        }

                        override fun isCanceled(): Boolean = canceled.get()
                    }
            }

        val table = CustomHostsParser.parse("203.0.113.10 overridden.example").table
        val customDns = CustomHostsDns(delegate) { table }

        // Non-overridden host MUST delegate newCall() and preserve ServiceMetadata (ECH).
        val passthroughRecords = mutableListOf<Dns.Record>()
        customDns.newCall(Dns.Request("ech-enabled.example", 443)).enqueue(
            object : Dns.Callback {
                override fun onRecords(
                    call: Dns.Call,
                    complete: Boolean,
                    records: List<Dns.Record>,
                ) {
                    passthroughRecords += records
                }

                override fun onFailure(
                    call: Dns.Call,
                    e: IOException,
                ) = throw AssertionError(e)
            },
        )
        val serviceMeta = passthroughRecords.filterIsInstance<Dns.Record.ServiceMetadata>().singleOrNull()
        assertNotNull(serviceMeta)
        assertEquals(fakeEchConfig, serviceMeta!!.echConfigList)

        // Overridden host returns only overridden IP records and does not leak stale origin ECH metadata.
        val overrideRecords = mutableListOf<Dns.Record>()
        customDns.newCall(Dns.Request("overridden.example", 443)).enqueue(
            object : Dns.Callback {
                override fun onRecords(
                    call: Dns.Call,
                    complete: Boolean,
                    records: List<Dns.Record>,
                ) {
                    overrideRecords += records
                }

                override fun onFailure(
                    call: Dns.Call,
                    e: IOException,
                ) = throw AssertionError(e)
            },
        )
        assertEquals(
            listOf("203.0.113.10"),
            overrideRecords.filterIsInstance<Dns.Record.IpAddress>().map { it.address.hostAddress },
        )
        assertTrue(overrideRecords.filterIsInstance<Dns.Record.ServiceMetadata>().isEmpty())
    }
}
