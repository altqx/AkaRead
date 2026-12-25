package app.akaread.data.calibre

import app.akaread.data.metadata.COMIC_INFO_FILE
import app.akaread.data.metadata.ComicInfo
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID

sealed class CalibreSessionEvent {
    data class Connected(
        val libraryName: String,
    ) : CalibreSessionEvent()

    data class BookReceived(
        val relativePath: String,
        val bytesReceived: Long,
    ) : CalibreSessionEvent()

    data class Message(
        val text: String,
    ) : CalibreSessionEvent()

    data class Failed(
        val reason: String,
    ) : CalibreSessionEvent()

    data object Disconnected : CalibreSessionEvent()
}

class CalibreWirelessSession(
    private val localSourceRoot: File,
    private val password: String = "",
    private val allowRemoteDelete: Boolean = false,
    private val deviceName: String = "AkaRead",
    private val appVersion: String = "1.0",
    private val availableSpaceBytes: () -> Long = { localSourceRoot.usableSpace.coerceAtLeast(0L) },
    private val totalSpaceBytes: () -> Long = { localSourceRoot.totalSpace.coerceAtLeast(0L) },
    private val onEvent: (CalibreSessionEvent) -> Unit = {},
) {
    private val sessionReceivedByLpath = LinkedHashMap<String, File>()
    private val deviceUuid = UUID.randomUUID().toString()

    @Volatile
    private var activeSocket: Socket? = null

    fun close() {
        runCatching { activeSocket?.close() }
        activeSocket = null
    }

    fun runClient(
        host: String,
        port: Int,
        connectTimeoutMs: Int = 8_000,
    ) {
        val socket = Socket()
        activeSocket = socket
        try {
            socket.connect(InetSocketAddress(host, port), connectTimeoutMs)
            socket.soTimeout = 60_000
            runOnSocket(socket)
        } catch (e: Exception) {
            if (!socket.isClosed) {
                onEvent(CalibreSessionEvent.Failed(e.message ?: "Connection failed"))
            }
            throw e
        } finally {
            close()
            onEvent(CalibreSessionEvent.Disconnected)
        }
    }

    internal fun runOnSocket(socket: Socket) {
        activeSocket = socket
        val input = BufferedInputStream(socket.getInputStream())
        val output = BufferedOutputStream(socket.getOutputStream())
        try {
            while (!socket.isClosed) {
                val msg =
                    try {
                        CalibreWireCodec.readMessage(input)
                    } catch (_: EOFException) {
                        break
                    }
                val keepGoing = handleMessage(msg, input, output)
                if (!keepGoing) break
            }
        } finally {
            runCatching { output.flush() }
        }
    }

    private fun handleMessage(
        message: CalibreMessage,
        input: BufferedInputStream,
        output: BufferedOutputStream,
    ): Boolean {
        when (message.opcode) {
            CalibreOpcode.GET_INITIALIZATION_INFO -> {
                val serverProto = message.payload["serverProtocolVersion"]?.jsonPrimitive?.intOrNull ?: 0
                val challenge = message.payload["passwordChallenge"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val libraryName = message.payload["currentLibraryName"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val response =
                    buildJsonObject {
                        put("versionOK", JsonPrimitive(serverProto == CalibreWireCodec.PROTOCOL_VERSION))
                        put("appName", JsonPrimitive(deviceName))
                        put("acceptedExtensions", buildJsonArray { CalibreWireCodec.ACCEPTED_EXTENSIONS.forEach { add(JsonPrimitive(it)) } })
                        put("maxBookContentPacketLen", JsonPrimitive(CalibreWireCodec.DEFAULT_MAX_PACKET_LEN))
                        put("passwordHash", JsonPrimitive(CalibreWireCodec.sha1PasswordHash(password, challenge)))
                        put("canStreamBooks", JsonPrimitive(true))
                        put("canStreamMetadata", JsonPrimitive(true))
                        put("canReceiveBookBinary", JsonPrimitive(true))
                        put("canDeleteMultipleBooks", JsonPrimitive(true))
                        put("canSendOkToSendbook", JsonPrimitive(true))
                        put("canAcceptLibraryInfo", JsonPrimitive(true))
                        put("canUseCachedMetadata", JsonPrimitive(false))
                        put("cacheUsesLpaths", JsonPrimitive(true))
                        put("willAskForUpdateBooks", JsonPrimitive(false))
                        put("setTempMarkWhenReadInfoSynced", JsonPrimitive(false))
                        put("deviceKind", JsonPrimitive("Android"))
                        put("deviceName", JsonPrimitive(deviceName))
                        put("ccVersionNumber", JsonPrimitive(1))
                    }
                CalibreWireCodec.writeMessage(output, CalibreMessage(CalibreOpcode.OK, response))
                if (libraryName.isNotEmpty()) {
                    onEvent(CalibreSessionEvent.Connected(libraryName))
                }
            }

            CalibreOpcode.GET_DEVICE_INFORMATION -> {
                val info =
                    buildJsonObject {
                        put(
                            "device_info",
                            buildJsonObject {
                                put("device_store_uuid", JsonPrimitive(deviceUuid))
                                put("device_name", JsonPrimitive(deviceName))
                                put("location_code", JsonPrimitive("main"))
                            },
                        )
                        put("version", JsonPrimitive(appVersion))
                        put("device_version", JsonPrimitive(appVersion))
                    }
                CalibreWireCodec.writeMessage(output, CalibreMessage(CalibreOpcode.OK, info))
            }

            CalibreOpcode.SET_CALIBRE_DEVICE_INFO,
            CalibreOpcode.SET_CALIBRE_DEVICE_NAME,
            CalibreOpcode.SEND_BOOKLISTS,
            CalibreOpcode.SEND_BOOK_METADATA,
            CalibreOpcode.BOOK_DONE,
            CalibreOpcode.UPDATE_COLLECTIONS,
            -> {
                CalibreWireCodec.writeMessage(output, CalibreMessage(CalibreOpcode.OK, JsonObject(emptyMap())))
            }

            CalibreOpcode.SET_LIBRARY_INFO -> {
                val libName = message.payload["libraryName"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (libName.isNotEmpty()) {
                    onEvent(CalibreSessionEvent.Connected(libName))
                }
                CalibreWireCodec.writeMessage(output, CalibreMessage(CalibreOpcode.OK, JsonObject(emptyMap())))
            }

            CalibreOpcode.TOTAL_SPACE -> {
                CalibreWireCodec.writeMessage(
                    output,
                    CalibreMessage(
                        CalibreOpcode.OK,
                        buildJsonObject { put("total_space_on_device", JsonPrimitive(totalSpaceBytes())) },
                    ),
                )
            }

            CalibreOpcode.FREE_SPACE -> {
                CalibreWireCodec.writeMessage(
                    output,
                    CalibreMessage(
                        CalibreOpcode.OK,
                        buildJsonObject { put("free_space_on_device", JsonPrimitive(availableSpaceBytes())) },
                    ),
                )
            }

            CalibreOpcode.GET_BOOK_COUNT -> {
                CalibreWireCodec.writeMessage(
                    output,
                    CalibreMessage(
                        CalibreOpcode.OK,
                        buildJsonObject {
                            put("count", JsonPrimitive(0))
                            put("willStream", JsonPrimitive(true))
                            put("willScan", JsonPrimitive(false))
                        },
                    ),
                )
            }

            CalibreOpcode.GET_COLLECTIONS -> {
                CalibreWireCodec.writeMessage(
                    output,
                    CalibreMessage(
                        CalibreOpcode.OK,
                        buildJsonObject { put("collections", JsonArray(emptyList())) },
                    ),
                )
            }

            CalibreOpcode.SEND_BOOK -> {
                handleSendBook(message.payload, input, output)
            }

            CalibreOpcode.DELETE_BOOK -> {
                handleDeleteBook(message.payload, output)
            }

            CalibreOpcode.NOOP -> {
                val ejecting = message.payload["ejecting"]?.jsonPrimitive?.booleanOrNull == true
                CalibreWireCodec.writeMessage(output, CalibreMessage(CalibreOpcode.OK, JsonObject(emptyMap())))
                if (ejecting) return false
            }

            CalibreOpcode.DISPLAY_MESSAGE -> {
                val kind = message.payload["messageKind"]?.jsonPrimitive?.intOrNull
                val text = message.payload["message"]?.jsonPrimitive?.contentOrNull
                if (kind == CalibreMessageKind.PASSWORD_ERROR) {
                    onEvent(CalibreSessionEvent.Failed("Incorrect Calibre wireless password"))
                    return false
                }
                if (!text.isNullOrBlank()) {
                    onEvent(CalibreSessionEvent.Message(text))
                }
                CalibreWireCodec.writeMessage(output, CalibreMessage(CalibreOpcode.OK, JsonObject(emptyMap())))
            }

            CalibreOpcode.CALIBRE_BUSY -> {
                val other = message.payload["otherDevice"]?.jsonPrimitive?.contentOrNull.orEmpty()
                onEvent(CalibreSessionEvent.Failed("Calibre is busy with another device: $other"))
                return false
            }

            else -> {
                CalibreWireCodec.writeMessage(
                    output,
                    CalibreMessage(
                        CalibreOpcode.ERROR,
                        buildJsonObject { put("message", JsonPrimitive("Unsupported operation: ${message.opcode}")) },
                    ),
                )
            }
        }
        return true
    }

    private fun handleSendBook(
        payload: JsonObject,
        input: BufferedInputStream,
        output: BufferedOutputStream,
    ) {
        val rawLpath = payload["lpath"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val length = payload["length"]?.jsonPrimitive?.longOrNull ?: -1L
        val wantsOk = payload["wantsSendOkToSendbook"]?.jsonPrimitive?.booleanOrNull ?: true
        val metadata = payload["metadata"] as? JsonObject
        val series = metadata?.get("series")?.jsonPrimitive?.contentOrNull
        val title = metadata?.get("title")?.jsonPrimitive?.contentOrNull

        if (length < 0L) {
            sendError(output, "Invalid file length: $length")
            return
        }
        val freeBytes = availableSpaceBytes()
        if (length > Long.MAX_VALUE - MIN_FREE_MARGIN_BYTES || freeBytes < length + MIN_FREE_MARGIN_BYTES) {
            sendError(output, "Insufficient free storage for $rawLpath")
            return
        }
        val confined = CalibrePathSanitizer.resolveTarget(localSourceRoot, rawLpath, series, title)
        if (confined == null) {
            sendError(output, "Rejected unsafe or unsupported file path: $rawLpath")
            return
        }
        if (wantsOk) {
            CalibreWireCodec.writeMessage(
                output,
                CalibreMessage(
                    CalibreOpcode.OK,
                    buildJsonObject { put("lpath", JsonPrimitive(confined.relativePath)) },
                ),
            )
        }

        val targetDir = confined.targetFile.parentFile ?: throw IOException("Missing target directory")
        targetDir.mkdirs()
        val tmpFile = File(targetDir, ".${confined.fileName}.${System.nanoTime()}.tmp")
        try {
            FileOutputStream(tmpFile).use { fos ->
                val buffer = ByteArray(CalibreWireCodec.DEFAULT_MAX_PACKET_LEN)
                var remaining = length
                while (remaining > 0L) {
                    val toRead = minOf(remaining, buffer.size.toLong()).toInt()
                    val read = input.read(buffer, 0, toRead)
                    if (read == -1) throw EOFException("Calibre stream truncated during book upload")
                    fos.write(buffer, 0, read)
                    remaining -= read
                }
            }
            if (confined.targetFile.exists()) {
                confined.targetFile.delete()
            }
            if (!tmpFile.renameTo(confined.targetFile)) {
                tmpFile.copyTo(confined.targetFile, overwrite = true)
                tmpFile.delete()
            }
            sessionReceivedByLpath[confined.relativePath] = confined.targetFile
            writeSeriesComicInfoIfAbsent(targetDir, confined.seriesDirName, metadata)
            onEvent(CalibreSessionEvent.BookReceived(confined.relativePath, length))
        } catch (e: Throwable) {
            runCatching { tmpFile.delete() }
            throw e
        }
    }

    private fun handleDeleteBook(
        payload: JsonObject,
        output: BufferedOutputStream,
    ) {
        if (!allowRemoteDelete) {
            sendError(output, "Remote deletion is disabled in AkaRead")
            return
        }
        val lpaths =
            payload["lpaths"]
                ?.jsonArray
                ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                .orEmpty()
        CalibreWireCodec.writeMessage(output, CalibreMessage(CalibreOpcode.OK, JsonObject(emptyMap())))
        for (path in lpaths) {
            val trackedFile = sessionReceivedByLpath.remove(path)
            if (trackedFile != null && trackedFile.isFile) {
                runCatching { trackedFile.delete() }
            }
            CalibreWireCodec.writeMessage(
                output,
                CalibreMessage(
                    CalibreOpcode.OK,
                    buildJsonObject { put("uuid", JsonPrimitive(path)) },
                ),
            )
        }
    }

    private fun writeSeriesComicInfoIfAbsent(
        seriesDir: File,
        seriesName: String,
        metadata: JsonObject?,
    ) {
        val comicInfoFile = File(seriesDir, COMIC_INFO_FILE)
        if (comicInfoFile.exists() || metadata == null) return
        val authors =
            (metadata["authors"] as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
                ?.joinToString(", ")
                ?.takeIf { it.isNotEmpty() }
        val tags =
            (metadata["tags"] as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
                ?.joinToString(", ")
                ?.takeIf { it.isNotEmpty() }
        val summary = metadata["comments"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val comicInfo =
            ComicInfo(
                series = seriesName,
                writer = authors,
                summary = summary,
                genre = tags,
            )
        runCatching {
            comicInfoFile.writeText(comicInfo.toXml(), Charsets.UTF_8)
        }
    }

    private fun sendError(
        output: BufferedOutputStream,
        message: String,
    ) {
        CalibreWireCodec.writeMessage(
            output,
            CalibreMessage(
                CalibreOpcode.ERROR,
                buildJsonObject { put("message", JsonPrimitive(message)) },
            ),
        )
    }

    companion object {
        private const val MIN_FREE_MARGIN_BYTES = 16L * 1024L * 1024L
    }
}
