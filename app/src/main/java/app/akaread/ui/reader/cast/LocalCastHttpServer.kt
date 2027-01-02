package app.akaread.ui.reader.cast

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale

class LocalCastHttpServer(
    private val stateFlow: StateFlow<CastSessionState>,
    private val pageLoader: suspend (chapterId: Long, pageIndex: Int) -> CastPagePayload?,
    private val onCommand: (CastRemoteCommand) -> Unit,
    private val bindAddress: InetAddress = InetAddress.getByName("0.0.0.0"),
    private val preferredPort: Int = DEFAULT_PORT,
    val sessionToken: String = generateSessionToken(),
) : Closeable {
    private val json = Json { encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> })
    private val connectionSlots = Semaphore(MAX_CONCURRENT_CONNECTIONS)

    @Volatile
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    val boundPort: Int
        get() = serverSocket?.localPort ?: -1

    val isRunning: Boolean
        get() = serverSocket?.isClosed == false

    fun start(): Int {
        if (isRunning) return boundPort
        val socket =
            try {
                ServerSocket(preferredPort, 16, bindAddress)
            } catch (_: IOException) {
                ServerSocket(0, 16, bindAddress)
            }
        serverSocket = socket
        acceptJob =
            scope.launch {
                while (!socket.isClosed) {
                    val client =
                        try {
                            socket.accept()
                        } catch (_: IOException) {
                            break
                        }
                    scope.launch {
                        client.use { accepted ->
                            connectionSlots.withPermit {
                                handleClient(accepted)
                            }
                        }
                    }
                }
            }
        return socket.localPort
    }

    override fun close() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptJob?.cancel()
        acceptJob = null
        scope.cancel()
    }

    private suspend fun handleClient(client: Socket) {
        try {
            client.soTimeout = SOCKET_READ_TIMEOUT_MS
            val input = BufferedInputStream(client.getInputStream())
            val output = BufferedOutputStream(client.getOutputStream())
            val request = readHttpRequest(input) ?: run {
                writeResponse(output, 400, "Bad Request", "text/plain; charset=utf-8", "Bad Request".toByteArray())
                return
            }

            val hostHeader = request.headers["host"]
            if (hostHeader.isNullOrBlank() || !isValidHostHeader(hostHeader, boundPort)) {
                writeResponse(output, 403, "Forbidden", "text/plain; charset=utf-8", "Invalid Host".toByteArray())
                return
            }

            val originHeader = request.headers["origin"]
            if (originHeader != null && !isMatchingOrigin(originHeader, hostHeader)) {
                writeResponse(output, 403, "Forbidden", "text/plain; charset=utf-8", "Forbidden Origin".toByteArray())
                return
            }

            val queryToken = request.queryParams["t"]
            val cookieToken = parseCookieToken(request.headers["cookie"])
            val headerToken = request.headers["x-cast-token"]

            if (request.path == "/" && request.method == "GET" && queryToken != null) {
                if (!constantTimeEquals(queryToken, sessionToken)) {
                    writeResponse(output, 401, "Unauthorized", "text/plain; charset=utf-8", "Unauthorized".toByteArray())
                    return
                }
                val extraHeaders =
                    mapOf(
                        "Location" to "/",
                        "Set-Cookie" to "$COOKIE_NAME=$sessionToken; Path=/; HttpOnly; SameSite=Strict",
                    )
                writeResponse(output, 302, "Found", "text/plain; charset=utf-8", ByteArray(0), extraHeaders)
                return
            }

            val authenticated =
                (cookieToken != null && constantTimeEquals(cookieToken, sessionToken)) ||
                    (headerToken != null && constantTimeEquals(headerToken, sessionToken)) ||
                    (queryToken != null && constantTimeEquals(queryToken, sessionToken))

            if (!authenticated) {
                writeResponse(output, 401, "Unauthorized", "text/plain; charset=utf-8", "Unauthorized".toByteArray())
                return
            }

            when {
                request.method == "GET" && request.path == "/" -> {
                    writeResponse(output, 200, "OK", "text/html; charset=utf-8", RECEIVER_HTML_BYTES)
                }

                request.method == "GET" && request.path == "/api/state" -> {
                    val sinceVersion = request.queryParams["since"]?.toLongOrNull()
                    val current =
                        if (sinceVersion != null && stateFlow.value.version == sinceVersion) {
                            withTimeoutOrNull(LONG_POLL_TIMEOUT_MS) {
                                stateFlow.first { it.version != sinceVersion }
                            } ?: stateFlow.value
                        } else {
                            stateFlow.value
                        }
                    val dto =
                        CastWireStateDto(
                            seriesTitle = current.seriesTitle,
                            chapterName = current.chapterName,
                            chapterId = current.chapterId,
                            pageIndex = current.pageIndex,
                            totalPages = current.totalPages,
                            version = current.version,
                            fitMode = current.config.fitMode.wireValue,
                            rotationDegrees = current.config.orientation.degrees,
                            backgroundHex = String.format(Locale.US, "#%06X", current.config.backgroundColor and 0xFFFFFF),
                        )
                    val payload = json.encodeToString(dto).toByteArray(Charsets.UTF_8)
                    writeResponse(output, 200, "OK", "application/json; charset=utf-8", payload)
                }

                request.method == "GET" && request.path.startsWith("/api/page/") -> {
                    val pageMatch = PAGE_ROUTE_REGEX.matchEntire(request.path)
                    if (pageMatch == null) {
                        writeResponse(output, 404, "Not Found", "text/plain; charset=utf-8", "Not Found".toByteArray())
                        return
                    }
                    val chapterId = pageMatch.groupValues[1].toLongOrNull()
                    val pageIndex = pageMatch.groupValues[2].toIntOrNull()
                    val activeChapterId = stateFlow.value.chapterId
                    if (chapterId == null || pageIndex == null || chapterId != activeChapterId || pageIndex < 0) {
                        writeResponse(output, 404, "Not Found", "text/plain; charset=utf-8", "Not Found".toByteArray())
                        return
                    }
                    val payload = pageLoader(chapterId, pageIndex)
                    if (payload == null) {
                        writeResponse(output, 404, "Not Found", "text/plain; charset=utf-8", "Not Found".toByteArray())
                        return
                    }
                    writeResponse(output, 200, "OK", payload.contentType, payload.bytes)
                }

                request.method == "POST" && request.path == "/api/control" -> {
                    val action = request.queryParams["action"]?.lowercase(Locale.ROOT)
                    val command =
                        when (action) {
                            "next_page" -> CastRemoteCommand.NEXT_PAGE
                            "prev_page" -> CastRemoteCommand.PREV_PAGE
                            "next_chapter" -> CastRemoteCommand.NEXT_CHAPTER
                            "prev_chapter" -> CastRemoteCommand.PREV_CHAPTER
                            else -> null
                        }
                    if (command == null) {
                        writeResponse(output, 400, "Bad Request", "text/plain; charset=utf-8", "Unknown action".toByteArray())
                        return
                    }
                    onCommand(command)
                    writeResponse(output, 200, "OK", "application/json; charset=utf-8", """{"ok":true}""".toByteArray())
                }

                else -> {
                    writeResponse(output, 404, "Not Found", "text/plain; charset=utf-8", "Not Found".toByteArray())
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            return
        }
    }

    private fun readHttpRequest(input: BufferedInputStream): ParsedHttpRequest? {
        val headerBytes = ByteArray(MAX_HEADER_BYTES)
        var length = 0
        var headerEnd = -1
        while (length < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b == -1) return null
            headerBytes[length++] = b.toByte()
            if (length >= 4 &&
                headerBytes[length - 4] == '\r'.code.toByte() &&
                headerBytes[length - 3] == '\n'.code.toByte() &&
                headerBytes[length - 2] == '\r'.code.toByte() &&
                headerBytes[length - 1] == '\n'.code.toByte()
            ) {
                headerEnd = length - 4
                break
            }
        }
        if (headerEnd <= 0) return null
        val headerText = String(headerBytes, 0, headerEnd, Charsets.ISO_8859_1)
        val lines = headerText.split("\r\n")
        if (lines.isEmpty()) return null
        val requestLine = lines[0].split(' ')
        if (requestLine.size < 2) return null
        val method = requestLine[0].uppercase(Locale.ROOT)
        val rawTarget = requestLine[1]
        if ('\u0000' in rawTarget || ".." in rawTarget) return null

        val pathPart = rawTarget.substringBefore('?')
        val queryPart = rawTarget.substringAfter('?', "")
        val queryParams = linkedMapOf<String, String>()
        if (queryPart.isNotEmpty()) {
            for (pair in queryPart.split('&')) {
                if (pair.isEmpty()) continue
                val key = pair.substringBefore('=')
                val value = pair.substringAfter('=', "")
                queryParams[key] = value
            }
        }

        val headers = linkedMapOf<String, String>()
        for (i in 1 until lines.size) {
            val line = lines[i]
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val name = line.substring(0, colon).trim().lowercase(Locale.ROOT)
            val value = line.substring(colon + 1).trim()
            headers[name] = value
        }

        return ParsedHttpRequest(method = method, path = pathPart, queryParams = queryParams, headers = headers)
    }

    private fun writeResponse(
        output: BufferedOutputStream,
        statusCode: Int,
        statusText: String,
        contentType: String,
        body: ByteArray,
        extraHeaders: Map<String, String> = emptyMap(),
    ) {
        val sb = StringBuilder(256)
        sb.append("HTTP/1.1 ").append(statusCode).append(' ').append(statusText).append("\r\n")
        sb.append("Content-Type: ").append(contentType).append("\r\n")
        sb.append("Content-Length: ").append(body.size).append("\r\n")
        sb.append("Connection: close\r\n")
        sb.append("Cache-Control: no-store, no-cache, must-revalidate\r\n")
        sb.append("X-Content-Type-Options: nosniff\r\n")
        sb.append("X-Frame-Options: DENY\r\n")
        sb.append(
            "Content-Security-Policy: default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src 'self' blob: data:; connect-src 'self'\r\n",
        )
        for ((name, value) in extraHeaders) {
            sb.append(name).append(": ").append(value).append("\r\n")
        }
        sb.append("\r\n")
        output.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
        if (body.isNotEmpty()) {
            output.write(body)
        }
        output.flush()
    }

    private data class ParsedHttpRequest(
        val method: String,
        val path: String,
        val queryParams: Map<String, String>,
        val headers: Map<String, String>,
    )

    companion object {
        const val DEFAULT_PORT = 8765
        private const val COOKIE_NAME = "aka_cast"
        private const val MAX_HEADER_BYTES = 8 * 1024
        private const val MAX_CONCURRENT_CONNECTIONS = 8
        private const val SOCKET_READ_TIMEOUT_MS = 25_000
        private const val LONG_POLL_TIMEOUT_MS = 18_000L
        private val PAGE_ROUTE_REGEX = Regex("""^/api/page/(\d+)/(\d+)$""")

        fun generateSessionToken(random: SecureRandom = SecureRandom()): String {
            val bytes = ByteArray(16)
            random.nextBytes(bytes)
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }

        internal fun constantTimeEquals(
            a: String,
            b: String,
        ): Boolean = MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

        internal fun parseCookieToken(cookieHeader: String?): String? {
            if (cookieHeader.isNullOrBlank()) return null
            return cookieHeader
                .split(';')
                .map { it.trim() }
                .firstOrNull { it.startsWith("$COOKIE_NAME=") }
                ?.substringAfter('=')
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        }

        internal fun isValidHostHeader(
            hostHeader: String,
            expectedPort: Int,
        ): Boolean {
            val trimmed = hostHeader.trim()
            if (trimmed.isEmpty() || '\r' in trimmed || '\n' in trimmed || '/' in trimmed || '@' in trimmed) {
                return false
            }
            val parsed = runCatching { URI("http://$trimmed") }.getOrNull() ?: return false
            val host = parsed.host?.lowercase(Locale.ROOT) ?: return false
            val port = if (parsed.port > 0) parsed.port else 80
            if (expectedPort > 0 && port != expectedPort) return false
            return isAllowedLanOrLoopbackHost(host)
        }

        internal fun isMatchingOrigin(
            originHeader: String,
            hostHeader: String,
        ): Boolean {
            val origin = runCatching { URI(originHeader.trim()) }.getOrNull() ?: return false
            if (origin.scheme != "http" && origin.scheme != "https") return false
            val originHost = origin.host?.lowercase(Locale.ROOT) ?: return false
            val originPort = if (origin.port > 0) origin.port else if (origin.scheme == "https") 443 else 80
            val hostUri = runCatching { URI("http://${hostHeader.trim()}") }.getOrNull() ?: return false
            val expectedHost = hostUri.host?.lowercase(Locale.ROOT) ?: return false
            val expectedPort = if (hostUri.port > 0) hostUri.port else 80
            return originHost == expectedHost && originPort == expectedPort
        }

        private fun isAllowedLanOrLoopbackHost(host: String): Boolean {
            val bare = host.removePrefix("[").removeSuffix("]")
            if (bare == "localhost" || bare == "::1") return true
            if (bare.endsWith(".local") || bare.endsWith(".lan")) return true
            if (isPrivateOrLoopbackIpv4Literal(bare)) return true
            if (':' in bare && isPrivateOrLinkLocalIpv6Literal(bare)) return true
            return false
        }

        private fun isPrivateOrLoopbackIpv4Literal(host: String): Boolean {
            val parts = host.split('.')
            if (parts.size != 4) return false
            val octets = IntArray(4)
            for (i in 0..3) {
                val part = parts[i]
                if (part.isEmpty() || part.length > 3 || !part.all(Char::isDigit)) return false
                val value = part.toIntOrNull() ?: return false
                if (value !in 0..255) return false
                octets[i] = value
            }
            val a = octets[0]
            val b = octets[1]
            return a == 127 ||
                a == 10 ||
                (a == 172 && b in 16..31) ||
                (a == 192 && b == 168) ||
                (a == 169 && b == 254)
        }

        private fun isPrivateOrLinkLocalIpv6Literal(host: String): Boolean {
            val lower = host.lowercase(Locale.ROOT)
            if (!lower.all { it in '0'..'9' || it in 'a'..'f' || it == ':' }) return false
            return lower == "::1" ||
                lower.startsWith("fc") ||
                lower.startsWith("fd") ||
                lower.startsWith("fe8") ||
                lower.startsWith("fe9") ||
                lower.startsWith("fea") ||
                lower.startsWith("feb")
        }

        private val RECEIVER_HTML_BYTES: ByteArray =
            """
            <!doctype html>
            <html lang="en">
            <head>
            <meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <title>AkaRead Cast</title>
            <style>
            html,body{margin:0;padding:0;width:100%;height:100%;background:#000;color:#fff;font-family:system-ui,sans-serif;overflow:hidden}
            #stage{width:100vw;height:100vh;display:flex;align-items:center;justify-content:center;overflow:auto}
            #page{display:block;max-width:100vw;max-height:100vh;object-fit:contain;transition:opacity .12s ease}
            #hud{position:fixed;bottom:14px;left:50%;transform:translateX(-50%);background:rgba(0,0,0,.65);padding:6px 14px;border-radius:999px;font-size:13px;opacity:.85;pointer-events:none}
            </style>
            </head>
            <body>
            <div id="stage"><img id="page" alt=""></div>
            <div id="hud">Connected to AkaRead</div>
            <script>
            let ver=-1,lastKey='';
            const img=document.getElementById('page'),hud=document.getElementById('hud');
            function applyLayout(s){
              document.body.style.background=s.backgroundHex||'#000';
              img.style.transform='rotate('+(s.rotationDegrees||0)+'deg)';
              if(s.fitMode==='fit_width'){img.style.maxWidth='100vw';img.style.maxHeight='none';img.style.width='100vw';img.style.height='auto';}
              else if(s.fitMode==='fit_height'){img.style.maxHeight='100vh';img.style.maxWidth='none';img.style.height='100vh';img.style.width='auto';}
              else if(s.fitMode==='original'){img.style.maxWidth='none';img.style.maxHeight='none';img.style.width='auto';img.style.height='auto';}
              else{img.style.maxWidth='100vw';img.style.maxHeight='100vh';img.style.width='auto';img.style.height='auto';}
            }
            async function poll(){
              try{
                const r=await fetch('/api/state'+(ver>=0?('?since='+ver):''),{cache:'no-store'});
                if(!r.ok)throw new Error(r.status);
                const s=await r.json();
                ver=s.version;
                applyLayout(s);
                const key=s.chapterId+':'+s.pageIndex;
                if(s.totalPages>0&&key!==lastKey){
                  lastKey=key;
                  img.src='/api/page/'+s.chapterId+'/'+s.pageIndex+'?v='+s.version;
                  if(s.pageIndex+1<s.totalPages){const p=new Image();p.src='/api/page/'+s.chapterId+'/'+(s.pageIndex+1);}
                }
                hud.textContent=(s.seriesTitle?s.seriesTitle+' · ':'')+(s.chapterName||'')+(s.totalPages>0?(' ('+(s.pageIndex+1)+'/'+s.totalPages+')'):'');
              }catch(e){hud.textContent='Waiting for AkaRead...';await new Promise(r=>setTimeout(r,1500));}
              poll();
            }
            document.addEventListener('keydown',e=>{
              if(e.key==='ArrowRight'||e.key===' ')fetch('/api/control?action=next_page',{method:'POST'});
              else if(e.key==='ArrowLeft')fetch('/api/control?action=prev_page',{method:'POST'});
            });
            poll();
            </script>
            </body>
            </html>
            """.trimIndent().toByteArray(Charsets.UTF_8)
    }
}
