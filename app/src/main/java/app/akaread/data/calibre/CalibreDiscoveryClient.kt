package app.akaread.data.calibre

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

class CalibreDiscoveryClient(
    private val context: Context,
) {
    suspend fun discover(timeoutMs: Long = 2_500L): List<CalibreDiscoveredServer> =
        withContext(Dispatchers.IO) {
            val discovered = linkedMapOf<String, CalibreDiscoveredServer>()
            discoverViaUdpBroadcast(timeoutMs).forEach { server ->
                discovered["${server.host}:${server.wirelessPort}"] = server
            }
            discoverViaNsd(timeoutMs = 1_200L).forEach { server ->
                discovered.putIfAbsent("${server.host}:${server.wirelessPort}", server)
            }
            discovered.values.toList()
        }

    private fun discoverViaUdpBroadcast(timeoutMs: Long): List<CalibreDiscoveredServer> {
        val results = mutableListOf<CalibreDiscoveredServer>()
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket().apply {
                broadcast = true
                soTimeout = 400
            }
            val probeBytes = "hi there".toByteArray(Charsets.UTF_8)
            val broadcastAddr = InetAddress.getByName("255.255.255.255")
            for (port in CalibreWireCodec.BROADCAST_PORTS) {
                runCatching {
                    socket.send(DatagramPacket(probeBytes, probeBytes.size, broadcastAddr, port))
                }
            }
            val deadline = System.currentTimeMillis() + timeoutMs
            val recvBuf = ByteArray(1024)
            while (System.currentTimeMillis() < deadline) {
                val packet = DatagramPacket(recvBuf, recvBuf.size)
                try {
                    socket.receive(packet)
                    val senderIp = packet.address?.hostAddress ?: continue
                    val text = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
                    CalibreDiscoveredServer.parseBroadcastReply(text, senderIp)?.let(results::add)
                } catch (_: SocketTimeoutException) {
                    if (results.isNotEmpty()) break
                }
            }
        } catch (e: Exception) {
            Timber.w(e, "Calibre UDP broadcast discovery failed")
        } finally {
            runCatching { socket?.close() }
        }
        return results
    }

    @Suppress("DEPRECATION")
    private suspend fun discoverViaNsd(timeoutMs: Long): List<CalibreDiscoveredServer> {
        val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return emptyList()
        val results = mutableListOf<CalibreDiscoveredServer>()
        val channel = Channel<CalibreDiscoveredServer>(Channel.UNLIMITED)
        val listener =
            object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(serviceType: String) = Unit

                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    runCatching {
                        nsdManager.resolveService(
                            serviceInfo,
                            object : NsdManager.ResolveListener {
                                override fun onResolveFailed(
                                    info: NsdServiceInfo,
                                    errorCode: Int,
                                ) = Unit

                                override fun onServiceResolved(info: NsdServiceInfo) {
                                    val host = info.host?.hostAddress ?: return
                                    val port = info.port.takeIf { it in 1..65535 } ?: return
                                    channel.trySend(
                                        CalibreDiscoveredServer(
                                            displayName = info.serviceName.ifBlank { host },
                                            host = host,
                                            wirelessPort = port,
                                        ),
                                    )
                                }
                            },
                        )
                    }
                }

                override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit

                override fun onDiscoveryStopped(serviceType: String) = Unit

                override fun onStartDiscoveryFailed(
                    serviceType: String,
                    errorCode: Int,
                ) = Unit

                override fun onStopDiscoveryFailed(
                    serviceType: String,
                    errorCode: Int,
                ) = Unit
            }
        try {
            nsdManager.discoverServices(CalibreWireCodec.MDNS_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
            withTimeoutOrNull(timeoutMs) {
                for (server in channel) {
                    results.add(server)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "Calibre NSD discovery failed")
        } finally {
            runCatching { nsdManager.stopServiceDiscovery(listener) }
            channel.close()
        }
        return results
    }
}
