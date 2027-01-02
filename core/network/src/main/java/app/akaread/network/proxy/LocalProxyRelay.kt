package app.akaread.network.proxy

import android.webkit.HttpAuthHandler
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import app.akaread.extension.abi.WebViewPackageSpoofGate
import app.akaread.network.dns.CustomHostsTable
import app.akaread.network.dns.parseNumericIpLiteral
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okio.ByteString.Companion.toByteString
import timber.log.Timber
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Collections
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * In-process loopback HTTP/CONNECT proxy relay on 127.0.0.1:0.
 *
 * Bridges Chromium WebView (which lacks SOCKS5 username/password auth and per-Source proxy routing)
 * and OkHttp authenticated SOCKS5 calls without using the process-global [java.net.Authenticator].
 */
class LocalProxyRelay(
    private val routeResolver: (host: String) -> ResolvedProxy,
    private val customHostsProvider: () -> CustomHostsTable = { CustomHostsTable.EMPTY },
    private val connectTimeoutMillis: Int = DEFAULT_CONNECT_TIMEOUT_MS,
    private val idleTimeoutMillis: Int = DEFAULT_IDLE_TIMEOUT_MS,
    maxConcurrentConnections: Int = DEFAULT_MAX_CONCURRENT,
    private val halfCloseTimeoutMillis: Int = DEFAULT_HALF_CLOSE_TIMEOUT_MS,
) {
    private val lock = Any()
    private val running = AtomicBoolean(false)
    private val concurrency = Semaphore(maxConcurrentConnections)
    private val activeSockets: MutableSet<Socket> = Collections.synchronizedSet(HashSet())

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var acceptThread: Thread? = null

    @Volatile
    private var workerPool: ExecutorService? = null

    @Volatile
    private var authPassword: String = generateSecretToken()

    @Volatile
    private var expectedAuthHeader: String = Credentials.basic(RELAY_USER, authPassword, Charsets.UTF_8)

    val isRunning: Boolean
        get() = running.get()

    val port: Int
        get() = serverSocket?.localPort?.takeIf { running.get() && it > 0 } ?: -1

    val username: String
        get() = RELAY_USER

    val password: String
        get() = authPassword

    val basicAuthHeaderValue: String
        get() = expectedAuthHeader

    fun ensureStarted(): Int {
        if (running.get()) {
            val currentPort = serverSocket?.localPort ?: -1
            if (currentPort > 0) return currentPort
        }
        return synchronized(lock) {
            if (running.get()) {
                val existing = serverSocket?.localPort ?: -1
                if (existing > 0) return@synchronized existing
            }
            authPassword = generateSecretToken()
            expectedAuthHeader = Credentials.basic(RELAY_USER, authPassword, Charsets.UTF_8)

            val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
            val pool =
                Executors.newCachedThreadPool { runnable ->
                    Thread(runnable, "akaread-proxy-relay-worker").apply { isDaemon = true }
                }
            serverSocket = server
            workerPool = pool
            running.set(true)

            val thread =
                Thread({ acceptLoop(server, pool) }, "akaread-proxy-relay-accept").apply {
                    isDaemon = true
                    start()
                }
            acceptThread = thread
            server.localPort
        }
    }

    fun stop() {
        val serverToClose: ServerSocket?
        val poolToClose: ExecutorService?
        synchronized(lock) {
            if (!running.getAndSet(false)) return
            serverToClose = serverSocket
            poolToClose = workerPool
            serverSocket = null
            workerPool = null
            acceptThread = null
        }
        runCatching { serverToClose?.close() }
        val socketsSnapshot = synchronized(activeSockets) { activeSockets.toList() }
        socketsSnapshot.forEach { runCatching { it.close() } }
        activeSockets.clear()
        poolToClose?.shutdownNow()
    }

    fun handleWebViewHttpAuth(
        handler: HttpAuthHandler,
        host: String?,
        realm: String?,
        attempts: AtomicInteger,
    ): Boolean {
        if (!running.get()) return false
        if (host != LOOPBACK_HOST || realm != RELAY_REALM) return false
        if (attempts.incrementAndGet() > MAX_WEBVIEW_AUTH_RETRIES) {
            handler.cancel()
            return true
        }
        handler.proceed(RELAY_USER, authPassword)
        return true
    }

    private fun acceptLoop(
        server: ServerSocket,
        pool: ExecutorService,
    ) {
        while (running.get() && !server.isClosed) {
            val client =
                try {
                    server.accept()
                } catch (_: IOException) {
                    break
                }
            if (!concurrency.tryAcquire()) {
                runCatching {
                    client.getOutputStream().write(HTTP_503_BUSY)
                    client.close()
                }
                continue
            }
            try {
                pool.execute {
                    try {
                        handleClient(client)
                    } finally {
                        concurrency.release()
                    }
                }
            } catch (_: Exception) {
                concurrency.release()
                runCatching { client.close() }
            }
        }
    }

    private fun handleClient(client: Socket) {
        trackSocket(client)
        try {
            client.soTimeout = idleTimeoutMillis
            client.tcpNoDelay = true
            val input = BufferedInputStream(client.getInputStream(), BUFFER_SIZE)
            val output = client.getOutputStream()

            val headerBlock = readHttpHeaderBlock(input) ?: return
            val lines = headerBlock.split("\r\n")
            val requestLine = lines.firstOrNull()?.trim().orEmpty()
            val parts = requestLine.split(' ')
            if (parts.size < 3) {
                output.write(HTTP_400_BAD_REQUEST)
                output.flush()
                return
            }
            val method = parts[0].uppercase(Locale.ROOT)
            val target = parts[1]
            val httpVersion = parts[2]

            val headers = parseHeaders(lines.drop(1))
            val proxyAuth = headers.firstOrNull { it.first.equals("Proxy-Authorization", ignoreCase = true) }?.second
            if (!isAuthorized(proxyAuth)) {
                output.write(HTTP_407_PROXY_AUTH_REQUIRED)
                output.flush()
                return
            }

            if (method == "CONNECT") {
                handleConnect(target, input, output, client)
            } else {
                handlePlainHttp(method, target, httpVersion, headers, input, output, client)
            }
        } catch (_: IOException) {
        } finally {
            untrackAndClose(client)
        }
    }

    private fun handleConnect(
        authority: String,
        clientInput: BufferedInputStream,
        clientOutput: OutputStream,
        clientSocket: Socket,
    ) {
        val (targetHost, targetPort) =
            parseAuthority(authority, defaultPort = 443) ?: run {
                clientOutput.write(HTTP_400_BAD_REQUEST)
                clientOutput.flush()
                return
            }
        val resolved = routeResolver(targetHost)
        val upstream =
            try {
                openUpstreamSocket(targetHost, targetPort, resolved)
            } catch (_: IOException) {
                clientOutput.write(HTTP_502_BAD_GATEWAY)
                clientOutput.flush()
                return
            }

        trackSocket(upstream.socket)
        try {
            clientOutput.write(HTTP_200_ESTABLISHED)
            clientOutput.flush()
            relayBidirectional(clientSocket, clientInput, clientOutput, upstream.socket, upstream.input)
        } finally {
            untrackAndClose(upstream.socket)
        }
    }

    private fun handlePlainHttp(
        method: String,
        target: String,
        httpVersion: String,
        headers: List<Pair<String, String>>,
        clientInput: BufferedInputStream,
        clientOutput: OutputStream,
        clientSocket: Socket,
    ) {
        val parsedUrl = target.toHttpUrlOrNull()
        val targetHost: String
        val targetPort: Int
        val originFormTarget: String
        if (parsedUrl != null) {
            targetHost = parsedUrl.host
            targetPort = parsedUrl.port
            originFormTarget =
                buildString {
                    append(parsedUrl.encodedPath.ifEmpty { "/" })
                    parsedUrl.encodedQuery?.let {
                        append('?')
                        append(it)
                    }
                }
        } else {
            val hostHeader = headers.firstOrNull { it.first.equals("Host", ignoreCase = true) }?.second
            val parsedAuthority = hostHeader?.let { parseAuthority(it, defaultPort = 80) }
            if (parsedAuthority == null) {
                clientOutput.write(HTTP_400_BAD_REQUEST)
                clientOutput.flush()
                return
            }
            targetHost = parsedAuthority.first
            targetPort = parsedAuthority.second
            originFormTarget = target
        }

        val resolved = routeResolver(targetHost)
        val upstream =
            try {
                if (resolved.endpoint.type == ProxyType.HTTP && resolved.endpoint.isActive) {
                    val socket = connectRawSocket(resolved.endpoint.host, resolved.endpoint.port)
                    UpstreamConnection(socket, socket.getInputStream())
                } else {
                    openUpstreamSocket(targetHost, targetPort, resolved)
                }
            } catch (_: IOException) {
                clientOutput.write(HTTP_502_BAD_GATEWAY)
                clientOutput.flush()
                return
            }

        trackSocket(upstream.socket)
        try {
            val upstreamOut = upstream.socket.getOutputStream()
            val forwardViaHttpProxy = resolved.endpoint.type == ProxyType.HTTP && resolved.endpoint.isActive
            val outboundTarget = if (forwardViaHttpProxy) target else originFormTarget
            val requestBuilder =
                StringBuilder().apply {
                    append(method).append(' ').append(outboundTarget).append(' ').append(httpVersion).append("\r\n")
                    var hasConnection = false
                    for ((name, value) in headers) {
                        if (name.equals("Proxy-Authorization", ignoreCase = true)) continue
                        if (name.equals("Proxy-Connection", ignoreCase = true)) continue
                        if (name.equals("Connection", ignoreCase = true)) {
                            hasConnection = true
                            append("Connection: close\r\n")
                        } else {
                            append(name).append(": ").append(value).append("\r\n")
                        }
                    }
                    if (!hasConnection) {
                        append("Connection: close\r\n")
                    }
                    if (forwardViaHttpProxy && resolved.credentials != null && resolved.credentials.isPresent) {
                        append("Proxy-Authorization: ")
                        append(Credentials.basic(resolved.credentials.username, resolved.credentials.password, Charsets.UTF_8))
                        append("\r\n")
                    }
                    append("\r\n")
                }
            upstreamOut.write(requestBuilder.toString().toByteArray(Charsets.ISO_8859_1))
            upstreamOut.flush()
            relayBidirectional(clientSocket, clientInput, clientOutput, upstream.socket, upstream.input)
        } finally {
            untrackAndClose(upstream.socket)
        }
    }

    private data class UpstreamConnection(
        val socket: Socket,
        val input: InputStream,
    )

    private fun openUpstreamSocket(
        targetHost: String,
        targetPort: Int,
        resolved: ResolvedProxy,
    ): UpstreamConnection =
        when (resolved.endpoint.type) {
            ProxyType.DIRECT -> {
                val socket = connectDirectWithCustomHosts(targetHost, targetPort)
                UpstreamConnection(socket, socket.getInputStream())
            }
            ProxyType.HTTP -> connectViaHttpProxy(targetHost, targetPort, resolved.endpoint, resolved.credentials)
            ProxyType.SOCKS5 -> {
                val socket = connectViaSocks5(targetHost, targetPort, resolved.endpoint, resolved.credentials)
                UpstreamConnection(socket, socket.getInputStream())
            }
        }

    private fun connectDirectWithCustomHosts(
        targetHost: String,
        targetPort: Int,
    ): Socket {
        val overridden = customHostsProvider().resolve(targetHost)
        if (!overridden.isNullOrEmpty()) {
            var lastError: IOException? = null
            for (address in overridden) {
                val socket = Socket()
                try {
                    socket.soTimeout = idleTimeoutMillis
                    socket.tcpNoDelay = true
                    socket.connect(InetSocketAddress(address, targetPort), connectTimeoutMillis)
                    return socket
                } catch (e: IOException) {
                    runCatching { socket.close() }
                    lastError = e
                }
            }
            throw lastError ?: IOException("Failed to connect to $targetHost:$targetPort")
        }
        return connectRawSocket(targetHost, targetPort)
    }

    private fun connectRawSocket(
        host: String,
        port: Int,
    ): Socket =
        Socket().apply {
            soTimeout = idleTimeoutMillis
            tcpNoDelay = true
            connect(InetSocketAddress(host, port), connectTimeoutMillis)
        }

    private fun connectViaHttpProxy(
        targetHost: String,
        targetPort: Int,
        endpoint: ProxyEndpoint,
        credentials: ProxyCredentials?,
    ): UpstreamConnection {
        val socket = connectRawSocket(endpoint.host, endpoint.port)
        try {
            val hostAuthority = if (':' in targetHost) "[$targetHost]:$targetPort" else "$targetHost:$targetPort"
            val req =
                buildString {
                    append("CONNECT ").append(hostAuthority).append(" HTTP/1.1\r\n")
                    append("Host: ").append(hostAuthority).append("\r\n")
                    if (credentials != null && credentials.isPresent) {
                        append("Proxy-Authorization: ")
                        append(Credentials.basic(credentials.username, credentials.password, Charsets.UTF_8))
                        append("\r\n")
                    }
                    append("\r\n")
                }
            val out = socket.getOutputStream()
            out.write(req.toByteArray(Charsets.ISO_8859_1))
            out.flush()
            val bufferedInput = BufferedInputStream(socket.getInputStream(), BUFFER_SIZE)
            val headerBlock =
                readHttpHeaderBlock(bufferedInput)
                    ?: throw IOException("Upstream HTTP proxy closed during CONNECT")
            val statusLine = headerBlock.substringBefore("\r\n")
            val statusCode = statusLine.split(' ').getOrNull(1)?.toIntOrNull()
            if (statusCode != 200) {
                throw IOException("Upstream HTTP proxy rejected CONNECT with status $statusCode")
            }
            return UpstreamConnection(socket, bufferedInput)
        } catch (e: IOException) {
            runCatching { socket.close() }
            throw e
        }
    }

    // RFC 1928 SOCKS5 + RFC 1929 Username/Password auth using ATYP=0x03 DOMAINNAME to avoid local DNS leaks.
    private fun connectViaSocks5(
        targetHost: String,
        targetPort: Int,
        endpoint: ProxyEndpoint,
        credentials: ProxyCredentials?,
    ): Socket {
        val socket = connectRawSocket(endpoint.host, endpoint.port)
        try {
            val input = socket.getInputStream()
            val output = socket.getOutputStream()

            val hasAuth = credentials != null && credentials.isPresent
            if (hasAuth) {
                output.write(byteArrayOf(0x05, 0x02, 0x00, 0x02))
            } else {
                output.write(byteArrayOf(0x05, 0x01, 0x00))
            }
            output.flush()

            val methodReply = readExact(input, 2)
            if (methodReply[0] != 0x05.toByte()) {
                throw IOException("Invalid SOCKS5 version: ${methodReply[0]}")
            }
            when (methodReply[1].toInt() and 0xFF) {
                0x00 -> Unit
                0x02 -> {
                    val creds = credentials ?: throw IOException("SOCKS5 proxy requires authentication")
                    val userBytes = creds.username.toByteArray(Charsets.UTF_8)
                    val passBytes = creds.password.toByteArray(Charsets.UTF_8)
                    if (userBytes.size > 255 || passBytes.size > 255) {
                        throw IOException("SOCKS5 credentials exceed 255 bytes")
                    }
                    val authPacket = ByteArray(3 + userBytes.size + passBytes.size)
                    authPacket[0] = 0x01
                    authPacket[1] = userBytes.size.toByte()
                    userBytes.copyInto(authPacket, 2)
                    authPacket[2 + userBytes.size] = passBytes.size.toByte()
                    passBytes.copyInto(authPacket, 3 + userBytes.size)
                    output.write(authPacket)
                    output.flush()

                    val authReply = readExact(input, 2)
                    if (authReply[1] != 0x00.toByte()) {
                        throw IOException("SOCKS5 authentication failed (status=${authReply[1]})")
                    }
                }
                else -> throw IOException("SOCKS5 proxy selected unsupported auth method ${methodReply[1]}")
            }

            val connectReq = buildSocks5ConnectPacket(targetHost, targetPort)
            output.write(connectReq)
            output.flush()

            val header = readExact(input, 4)
            if (header[0] != 0x05.toByte()) {
                throw IOException("Invalid SOCKS5 reply version: ${header[0]}")
            }
            if (header[1] != 0x00.toByte()) {
                throw IOException("SOCKS5 CONNECT failed with code ${header[1].toInt() and 0xFF}")
            }
            when (header[3].toInt() and 0xFF) {
                0x01 -> readExact(input, 4 + 2)
                0x04 -> readExact(input, 16 + 2)
                0x03 -> {
                    val domainLen = readExact(input, 1)[0].toInt() and 0xFF
                    readExact(input, domainLen + 2)
                }
                else -> throw IOException("Unsupported SOCKS5 reply address type: ${header[3]}")
            }
            return socket
        } catch (e: IOException) {
            runCatching { socket.close() }
            throw e
        }
    }

    private fun buildSocks5ConnectPacket(
        targetHost: String,
        targetPort: Int,
    ): ByteArray {
        val numeric = parseNumericIpLiteral(targetHost)
        val out = ByteArrayOutputStream(32)
        out.write(0x05)
        out.write(0x01)
        out.write(0x00)
        when (numeric) {
            is Inet4Address -> {
                out.write(0x01)
                out.write(numeric.address)
            }
            is Inet6Address -> {
                out.write(0x04)
                out.write(numeric.address)
            }
            else -> {
                val hostBytes = targetHost.toByteArray(Charsets.US_ASCII)
                if (hostBytes.size > 255) {
                    throw IOException("Target hostname exceeds 255 bytes: $targetHost")
                }
                out.write(0x03)
                out.write(hostBytes.size)
                out.write(hostBytes)
            }
        }
        out.write((targetPort ushr 8) and 0xFF)
        out.write(targetPort and 0xFF)
        return out.toByteArray()
    }

    private fun relayBidirectional(
        clientSocket: Socket,
        clientInput: InputStream,
        clientOutput: OutputStream,
        upstreamSocket: Socket,
        upstreamInput: InputStream,
    ) {
        val upstreamOutput = upstreamSocket.getOutputStream()
        val pool = workerPool ?: return

        val clientToUpstream =
            pool.submit {
                try {
                    pipe(clientInput, upstreamOutput)
                    runCatching { upstreamSocket.shutdownOutput() }
                } catch (_: IOException) {
                    runCatching { upstreamSocket.close() }
                }
            }
        try {
            pipe(upstreamInput, clientOutput)
            runCatching { clientSocket.shutdownOutput() }
        } catch (_: IOException) {
            runCatching { clientSocket.close() }
        } finally {
            val drainTimeoutMs = minOf(halfCloseTimeoutMillis, idleTimeoutMillis).coerceAtLeast(1).toLong()
            try {
                clientToUpstream.get(drainTimeoutMs, TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
                runCatching { clientSocket.close() }
                runCatching { upstreamSocket.close() }
                clientToUpstream.cancel(true)
            }
        }
    }

    private fun pipe(
        input: InputStream,
        output: OutputStream,
    ) {
        val buffer = ByteArray(BUFFER_SIZE)
        while (running.get()) {
            val read = input.read(buffer)
            if (read == -1) break
            output.write(buffer, 0, read)
            output.flush()
        }
    }

    private fun isAuthorized(headerValue: String?): Boolean {
        if (headerValue.isNullOrBlank()) return false
        return MessageDigest.isEqual(
            headerValue.trim().toByteArray(Charsets.UTF_8),
            expectedAuthHeader.toByteArray(Charsets.UTF_8),
        )
    }

    private fun trackSocket(socket: Socket) {
        activeSockets.add(socket)
    }

    private fun untrackAndClose(socket: Socket) {
        activeSockets.remove(socket)
        runCatching { socket.close() }
    }

    companion object {
        const val LOOPBACK_HOST = "127.0.0.1"
        const val RELAY_USER = "akaread"
        const val RELAY_REALM = "AkaReadLocalRelay"
        private const val MAX_WEBVIEW_AUTH_RETRIES = 2
        private const val MAX_HEADER_BYTES = 32 * 1024
        private const val BUFFER_SIZE = 16 * 1024
        private const val DEFAULT_CONNECT_TIMEOUT_MS = 30_000
        private const val DEFAULT_IDLE_TIMEOUT_MS = 300_000
        private const val DEFAULT_HALF_CLOSE_TIMEOUT_MS = 1_500
        private const val DEFAULT_MAX_CONCURRENT = 64

        private val HTTP_200_ESTABLISHED = "HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray(Charsets.ISO_8859_1)
        private val HTTP_400_BAD_REQUEST = "HTTP/1.1 400 Bad Request\r\nConnection: close\r\nContent-Length: 0\r\n\r\n".toByteArray(Charsets.ISO_8859_1)
        private val HTTP_407_PROXY_AUTH_REQUIRED =
            (
                "HTTP/1.1 407 Proxy Authentication Required\r\n" +
                    "Proxy-Authenticate: Basic realm=\"$RELAY_REALM\"\r\n" +
                    "Connection: close\r\n" +
                    "Content-Length: 0\r\n\r\n"
            ).toByteArray(Charsets.ISO_8859_1)
        private val HTTP_502_BAD_GATEWAY = "HTTP/1.1 502 Bad Gateway\r\nConnection: close\r\nContent-Length: 0\r\n\r\n".toByteArray(Charsets.ISO_8859_1)
        private val HTTP_503_BUSY = "HTTP/1.1 503 Service Unavailable\r\nConnection: close\r\nContent-Length: 0\r\n\r\n".toByteArray(Charsets.ISO_8859_1)

        private fun generateSecretToken(): String {
            val bytes = ByteArray(16)
            SecureRandom().nextBytes(bytes)
            return bytes.toByteString().base64Url().trimEnd('=')
        }

        private fun readHttpHeaderBlock(input: InputStream): String? {
            val out = ByteArrayOutputStream(512)
            var state = 0
            while (out.size() < MAX_HEADER_BYTES) {
                val b = input.read()
                if (b == -1) return null
                out.write(b)
                state =
                    when (state) {
                        0 -> if (b == '\r'.code) 1 else 0
                        1 -> if (b == '\n'.code) 2 else if (b == '\r'.code) 1 else 0
                        2 -> if (b == '\r'.code) 3 else 0
                        3 -> if (b == '\n'.code) 4 else if (b == '\r'.code) 1 else 0
                        else -> 0
                    }
                if (state == 4) {
                    val bytes = out.toByteArray()
                    return String(bytes, 0, bytes.size - 4, Charsets.ISO_8859_1)
                }
            }
            return null
        }

        private fun parseHeaders(lines: List<String>): List<Pair<String, String>> =
            lines.mapNotNull { line ->
                val colon = line.indexOf(':')
                if (colon <= 0) return@mapNotNull null
                line.substring(0, colon).trim() to line.substring(colon + 1).trim()
            }

        private fun parseAuthority(
            authority: String,
            defaultPort: Int,
        ): Pair<String, Int>? {
            val trimmed = authority.trim()
            if (trimmed.isEmpty()) return null
            return if (trimmed.startsWith("[")) {
                val close = trimmed.indexOf(']')
                if (close <= 1) return null
                val host = trimmed.substring(1, close)
                val portPart = trimmed.substring(close + 1)
                val port =
                    if (portPart.isEmpty()) {
                        defaultPort
                    } else if (portPart.startsWith(":")) {
                        portPart.substring(1).toIntOrNull() ?: return null
                    } else {
                        return null
                    }
                if (port !in 1..65535) null else host to port
            } else {
                val colon = trimmed.lastIndexOf(':')
                if (colon > 0 && trimmed.indexOf(':') == colon) {
                    val host = trimmed.substring(0, colon)
                    val port = trimmed.substring(colon + 1).toIntOrNull() ?: return null
                    if (host.isEmpty() || port !in 1..65535) null else host to port
                } else {
                    trimmed to defaultPort
                }
            }
        }

        private fun readExact(
            input: InputStream,
            count: Int,
        ): ByteArray {
            val buf = ByteArray(count)
            var offset = 0
            while (offset < count) {
                val read = input.read(buf, offset, count - offset)
                if (read == -1) throw EOFException("Unexpected EOF from SOCKS5 proxy")
                offset += read
            }
            return buf
        }
    }
}

class WebViewProxyBridge(
    private val ruleResolver: ProxyRuleResolver,
    private val relay: LocalProxyRelay,
) {
    private val lock = Any()

    @Volatile
    private var appliedPort: Int = -1
    private var syncGeneration: Long = 0L

    fun syncWithConfig(executor: Executor = Executor { it.run() }) {
        val proxyOverrideSupported =
            WebViewPackageSpoofGate.withSpoofing {
                WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)
            }
        if (!proxyOverrideSupported) return
        synchronized(lock) {
            if (!ruleResolver.hasAnyActiveProxy()) {
                if (appliedPort != -1 || relay.isRunning) {
                    val generation = ++syncGeneration
                    appliedPort = -1
                    runCatching {
                        WebViewPackageSpoofGate.withSpoofing {
                            ProxyController.getInstance().clearProxyOverride(executor) {
                                synchronized(lock) {
                                    if (syncGeneration == generation && !ruleResolver.hasAnyActiveProxy()) {
                                        relay.stop()
                                    }
                                }
                            }
                        }
                    }.onFailure {
                        Timber.w(it, "Failed to clear WebView proxy override")
                        if (syncGeneration == generation && !ruleResolver.hasAnyActiveProxy()) {
                            relay.stop()
                        }
                    }
                }
                return
            }

            syncGeneration++
            val port =
                runCatching { relay.ensureStarted() }
                    .onFailure { Timber.e(it, "Failed to start local WebView proxy relay") }
                    .getOrNull() ?: return
            if (appliedPort == port) return

            val config =
                ProxyConfig
                    .Builder()
                    .addProxyRule("http://${LocalProxyRelay.LOOPBACK_HOST}:$port")
                    .build()
            runCatching {
                WebViewPackageSpoofGate.withSpoofing {
                    ProxyController.getInstance().setProxyOverride(config, executor) {}
                }
                appliedPort = port
            }.onFailure {
                Timber.e(it, "Failed to apply WebView proxy override")
            }
        }
    }
}
