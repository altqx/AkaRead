package app.akaread.data.calibre

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

object CalibreOpcode {
    const val OK = 0
    const val SET_CALIBRE_DEVICE_INFO = 1
    const val SET_CALIBRE_DEVICE_NAME = 2
    const val GET_DEVICE_INFORMATION = 3
    const val TOTAL_SPACE = 4
    const val FREE_SPACE = 5
    const val GET_BOOK_COUNT = 6
    const val SEND_BOOKLISTS = 7
    const val SEND_BOOK = 8
    const val GET_INITIALIZATION_INFO = 9
    const val BOOK_DONE = 11
    const val NOOP = 12
    const val DELETE_BOOK = 13
    const val GET_BOOK_FILE_SEGMENT = 14
    const val GET_BOOK_METADATA = 15
    const val SEND_BOOK_METADATA = 16
    const val DISPLAY_MESSAGE = 17
    const val CALIBRE_BUSY = 18
    const val SET_LIBRARY_INFO = 19
    const val ERROR = 20
    const val GET_COLLECTIONS = 21
    const val UPDATE_COLLECTIONS = 22
}

object CalibreMessageKind {
    const val PASSWORD_ERROR = 1
    const val UPDATE_NEEDED = 2
    const val SHOW_TOAST = 3
}

data class CalibreMessage(
    val opcode: Int,
    val payload: JsonObject,
)

data class CalibreDiscoveredServer(
    val displayName: String,
    val host: String,
    val wirelessPort: Int,
    val contentServerPort: Int? = null,
) {
    companion object {
        private val REPLY_REGEX =
            Regex("""^calibre wireless device client \(on ([^)]+)\);(\d*),(\d+)$""")

        fun parseBroadcastReply(
            replyText: String,
            senderAddress: String,
        ): CalibreDiscoveredServer? {
            val match = REPLY_REGEX.matchEntire(replyText.trim()) ?: return null
            val hostLabel = match.groupValues[1].trim().ifEmpty { senderAddress }
            val contentPort = match.groupValues[2].toIntOrNull()?.takeIf { it in 1..65535 }
            val wirelessPort = match.groupValues[3].toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            return CalibreDiscoveredServer(
                displayName = hostLabel,
                host = senderAddress,
                wirelessPort = wirelessPort,
                contentServerPort = contentPort,
            )
        }
    }
}

object CalibreWireCodec {
    const val PROTOCOL_VERSION = 1
    const val DEFAULT_WIRELESS_PORT = 9090
    const val DEFAULT_MAX_PACKET_LEN = 65_536
    const val MAX_CONTROL_FRAME_BYTES = 16 * 1024 * 1024
    const val MDNS_SERVICE_TYPE = "_calibresmartdeviceapp._tcp."
    val BROADCAST_PORTS = intArrayOf(54982, 48123, 39001, 44044, 59678)
    val ACCEPTED_EXTENSIONS = listOf("cbz", "cbr", "cb7", "cbt", "epub", "pdf")

    private val json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    fun encode(message: CalibreMessage): ByteArray {
        val frame: JsonArray =
            buildJsonArray {
                add(JsonPrimitive(message.opcode))
                add(message.payload)
            }
        val bodyBytes = json.encodeToString(JsonArray.serializer(), frame).toByteArray(Charsets.UTF_8)
        val lengthPrefix = bodyBytes.size.toString().toByteArray(Charsets.US_ASCII)
        return ByteArray(lengthPrefix.size + bodyBytes.size).apply {
            lengthPrefix.copyInto(this, destinationOffset = 0)
            bodyBytes.copyInto(this, destinationOffset = lengthPrefix.size)
        }
    }

    fun writeMessage(
        output: OutputStream,
        message: CalibreMessage,
    ) {
        output.write(encode(message))
        output.flush()
    }

    fun readMessage(input: InputStream): CalibreMessage {
        val lengthDigits = StringBuilder(10)
        var firstPayloadByte = -1
        while (true) {
            val b = input.read()
            if (b == -1) throw EOFException("Calibre peer closed connection")
            if (b in '0'.code..'9'.code) {
                if (lengthDigits.length >= 10) {
                    throw IOException("Calibre frame length prefix exceeds limit")
                }
                lengthDigits.append(b.toChar())
            } else {
                firstPayloadByte = b
                break
            }
        }
        if (lengthDigits.isEmpty() || firstPayloadByte != '['.code) {
            throw IOException("Malformed Calibre frame prefix")
        }
        val frameLength =
            lengthDigits.toString().toIntOrNull()
                ?: throw IOException("Invalid Calibre frame length")
        if (frameLength < 4 || frameLength > MAX_CONTROL_FRAME_BYTES) {
            throw IOException("Calibre frame length out of bounds: $frameLength")
        }
        val body = ByteArray(frameLength)
        body[0] = firstPayloadByte.toByte()
        readFully(input, body, offset = 1, length = frameLength - 1)
        val parsed = json.parseToJsonElement(body.decodeToString()).jsonArray
        if (parsed.size != 2) {
            throw IOException("Calibre frame must be a 2-element JSON array")
        }
        return CalibreMessage(
            opcode = parsed[0].jsonPrimitive.int,
            payload = parsed[1].jsonObject,
        )
    }

    fun readFully(
        input: InputStream,
        buffer: ByteArray,
        offset: Int = 0,
        length: Int = buffer.size - offset,
    ) {
        var remaining = length
        var pos = offset
        while (remaining > 0) {
            val read = input.read(buffer, pos, remaining)
            if (read == -1) throw EOFException("Unexpected EOF reading Calibre payload")
            pos += read
            remaining -= read
        }
    }

    // Calibre smart_device_app PROTOCOL_VERSION 1 mandates SHA-1(UTF8(password) + UTF8(challenge)).
    fun sha1PasswordHash(
        password: String,
        challenge: String,
    ): String {
        if (challenge.isEmpty()) return ""
        val digest = MessageDigest.getInstance("SHA-1")
        digest.update(password.toByteArray(Charsets.UTF_8))
        digest.update(challenge.toByteArray(Charsets.UTF_8))
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
