package app.akaread.data.sync

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

@Serializable
data class KoSyncUserCredentials(
    val username: String,
    val password: String,
)

@Serializable
data class KoSyncProgress(
    val document: String,
    val progress: String,
    val percentage: Double,
    val device: String,
    @SerialName("device_id") val deviceId: String = "",
    val timestamp: Long = 0L,
)

class KoSyncRetryQueue(
    private val maxEntries: Int = MAX_ENTRIES,
) {
    init {
        require(maxEntries > 0) { "maxEntries must be positive" }
    }

    private val queue = LinkedHashMap<String, KoSyncProgress>()

    @Synchronized
    fun enqueue(progress: KoSyncProgress) {
        queue.remove(progress.document)
        queue[progress.document] = progress
        trimToMaxEntriesLocked()
    }

    @Synchronized
    fun snapshot(): List<KoSyncProgress> = queue.values.toList()

    @Synchronized
    fun size(): Int = queue.size

    @Synchronized
    fun clear() {
        queue.clear()
    }

    fun drain(sender: (KoSyncProgress) -> Boolean): Int {
        val pending =
            synchronized(this) {
                val copy = queue.values.toList()
                queue.clear()
                copy
            }
        var delivered = 0
        val remaining = mutableListOf<KoSyncProgress>()
        var nextIndex = 0
        try {
            while (nextIndex < pending.size) {
                val entry = pending[nextIndex]
                val ok =
                    try {
                        sender(entry)
                    } catch (e: SyncRedirectRejectedException) {
                        throw e
                    } catch (_: IOException) {
                        break
                    }
                nextIndex++
                if (ok) {
                    delivered++
                } else {
                    remaining += entry
                }
            }
        } finally {
            while (nextIndex < pending.size) {
                remaining += pending[nextIndex++]
            }
            if (remaining.isNotEmpty()) {
                synchronized(this) {
                    val newer = queue.values.toList()
                    queue.clear()
                    for (entry in remaining) {
                        queue[entry.document] = entry
                    }
                    for (entry in newer) {
                        queue.remove(entry.document)
                        queue[entry.document] = entry
                    }
                    trimToMaxEntriesLocked()
                }
            }
        }
        return delivered
    }

    private fun trimToMaxEntriesLocked() {
        while (queue.size > maxEntries) {
            val oldest = queue.keys.iterator()
            if (!oldest.hasNext()) break
            oldest.next()
            oldest.remove()
        }
    }

    companion object {
        const val MAX_ENTRIES = 200
    }
}

class KoSyncClient(
    baseClient: OkHttpClient,
    private val json: Json = DefaultJson,
    val retryQueue: KoSyncRetryQueue = KoSyncRetryQueue(),
) {
    private val client: OkHttpClient =
        baseClient
            .newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

    fun createUser(
        serverUrl: String,
        username: String,
        password: String,
    ): Boolean {
        val url = endpoint(serverUrl, "users", "create")
        val body =
            json.encodeToString(
                KoSyncUserCredentials.serializer(),
                KoSyncUserCredentials(username = username, password = hashPassword(password)),
            )
        val request =
            Request
                .Builder()
                .url(url)
                .header("Accept", ACCEPT_HEADER)
                .post(body.toRequestBody(MEDIA_TYPE_JSON))
                .build()
        return client.newCall(request).execute().use { response ->
            rejectRedirects(response.code, response.header("Location"))
            response.isSuccessful
        }
    }

    fun authenticate(
        serverUrl: String,
        username: String,
        password: String,
    ): Boolean {
        val url = endpoint(serverUrl, "users", "auth")
        val request =
            Request
                .Builder()
                .url(url)
                .header("Accept", ACCEPT_HEADER)
                .header(HEADER_AUTH_USER, username)
                .header(HEADER_AUTH_KEY, hashPassword(password))
                .get()
                .build()
        return client.newCall(request).execute().use { response ->
            rejectRedirects(response.code, response.header("Location"))
            response.isSuccessful
        }
    }

    fun pushProgress(
        serverUrl: String,
        username: String,
        passwordHash: String,
        progress: KoSyncProgress,
        enqueueOnFailure: Boolean = true,
    ): Boolean =
        try {
            if (sendProgressRequest(serverUrl, username, passwordHash, progress)) {
                true
            } else {
                if (enqueueOnFailure) retryQueue.enqueue(progress)
                false
            }
        } catch (e: SyncRedirectRejectedException) {
            throw e
        } catch (_: IOException) {
            if (enqueueOnFailure) retryQueue.enqueue(progress)
            false
        }

    fun drainRetryQueue(
        serverUrl: String,
        username: String,
        passwordHash: String,
    ): Int = retryQueue.drain { entry -> sendProgressRequest(serverUrl, username, passwordHash, entry) }

    private fun sendProgressRequest(
        serverUrl: String,
        username: String,
        passwordHash: String,
        progress: KoSyncProgress,
    ): Boolean {
        val url = endpoint(serverUrl, "syncs", "progress")
        val body = json.encodeToString(KoSyncProgress.serializer(), progress)
        val request =
            Request
                .Builder()
                .url(url)
                .header("Accept", ACCEPT_HEADER)
                .header(HEADER_AUTH_USER, username)
                .header(HEADER_AUTH_KEY, passwordHash)
                .put(body.toRequestBody(MEDIA_TYPE_JSON))
                .build()
        return client.newCall(request).execute().use { response ->
            rejectRedirects(response.code, response.header("Location"))
            response.isSuccessful
        }
    }

    fun pullProgress(
        serverUrl: String,
        username: String,
        passwordHash: String,
        documentHash: String,
    ): KoSyncProgress? {
        val url = endpoint(serverUrl, "syncs", "progress", documentHash)
        val request =
            Request
                .Builder()
                .url(url)
                .header("Accept", ACCEPT_HEADER)
                .header(HEADER_AUTH_USER, username)
                .header(HEADER_AUTH_KEY, passwordHash)
                .get()
                .build()
        return client.newCall(request).execute().use { response ->
            rejectRedirects(response.code, response.header("Location"))
            when {
                response.code == 404 -> null
                response.isSuccessful -> {
                    val raw = response.body?.string().orEmpty()
                    if (raw.isBlank() || raw.trim() == "{}") {
                        null
                    } else {
                        json.decodeFromString(KoSyncProgress.serializer(), raw)
                    }
                }
                else -> throw IOException("KOSync progress fetch failed with HTTP ${response.code}")
            }
        }
    }

    private fun endpoint(
        serverUrl: String,
        vararg segments: String,
    ) = serverUrl
        .trim()
        .trimEnd('/')
        .toHttpUrl()
        .newBuilder()
        .apply { segments.forEach { addPathSegment(it) } }
        .build()

    private fun rejectRedirects(
        statusCode: Int,
        location: String?,
    ) {
        if (statusCode in 300..399) {
            throw SyncRedirectRejectedException(statusCode, location)
        }
    }

    companion object {
        const val HEADER_AUTH_USER = "x-auth-user"
        const val HEADER_AUTH_KEY = "x-auth-key"
        private const val ACCEPT_HEADER = "application/vnd.koreader.v1+json"
        private const val CHUNK_SIZE = 1024
        private val MEDIA_TYPE_JSON = "application/json; charset=utf-8".toMediaType()
        private val DefaultJson =
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }

        fun hashPassword(password: String): String {
            val digest = MessageDigest.getInstance("MD5").digest(password.toByteArray(StandardCharsets.UTF_8))
            return digest.toLowerHex()
        }

        // KOReader util.partialMD5 samples 1024 bytes at offset 0 (i = -1) and 1024 * 4^i for i = 0..10.
        fun partialMd5(bytes: ByteArray): String {
            val md5 = MessageDigest.getInstance("MD5")
            for (i in -1..10) {
                val offset = if (i == -1) 0L else CHUNK_SIZE.toLong() shl (2 * i)
                if (offset >= bytes.size.toLong()) break
                val start = offset.toInt()
                val length = minOf(CHUNK_SIZE, bytes.size - start)
                if (length <= 0) break
                md5.update(bytes, start, length)
            }
            return md5.digest().toLowerHex()
        }

        fun partialMd5(file: File): String = RandomAccessFile(file, "r").use(::partialMd5)

        fun partialMd5(raf: RandomAccessFile): String {
            val md5 = MessageDigest.getInstance("MD5")
            val buffer = ByteArray(CHUNK_SIZE)
            val fileLength = raf.length()
            for (i in -1..10) {
                val offset = if (i == -1) 0L else CHUNK_SIZE.toLong() shl (2 * i)
                if (offset >= fileLength) break
                raf.seek(offset)
                val read = raf.read(buffer, 0, CHUNK_SIZE)
                if (read <= 0) break
                md5.update(buffer, 0, read)
            }
            return md5.digest().toLowerHex()
        }

        private fun ByteArray.toLowerHex(): String =
            buildString(size * 2) {
                for (b in this@toLowerHex) {
                    val v = b.toInt() and 0xFF
                    append("0123456789abcdef"[v ushr 4])
                    append("0123456789abcdef"[v and 0x0F])
                }
            }
    }
}
