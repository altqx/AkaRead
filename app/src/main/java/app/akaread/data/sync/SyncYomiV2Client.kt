package app.akaread.data.sync

import app.akaread.data.backup.BackupReader
import app.akaread.data.backup.BackupWriter
import app.akaread.data.backup.models.Backup
import app.akaread.data.backup.models.BackupExtensionItem
import app.akaread.data.backup.models.BackupManga
import app.akaread.data.backup.models.BackupProtoBuf
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.GzipSink
import okio.buffer
import okio.gzip
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

class SyncRedirectRejectedException(
    val statusCode: Int,
    val location: String?,
) : IOException("Rejected HTTP $statusCode redirect while sending sync credentials${location?.let { " to $it" }.orEmpty()}")

@Serializable
data class SyncCapabilities(
    @SerialName("protocol_version") val protocolVersion: Int = 2,
    @SerialName("supports_deletions") val supportsDeletions: Boolean = true,
    @SerialName("supports_chunked_merge") val supportsChunkedMerge: Boolean = true,
    @SerialName("supports_extension_items") val supportsExtensionItems: Boolean = true,
    @SerialName("max_payload_bytes") val maxPayloadBytes: Long = 64L * 1024L * 1024L,
)

@Serializable
data class SyncDeletion(
    @SerialName("entity_type") val entityType: String,
    @SerialName("entity_key") val entityKey: String,
    @SerialName("deleted_at_ms") val deletedAtMs: Long,
    @SerialName("device_id") val deviceId: String = "",
)

@Serializable
data class SyncDeletionBatch(
    val deletions: List<SyncDeletion>,
)

@Serializable
data class SyncDeletionResult(
    val accepted: Int = 0,
    val cursor: String? = null,
)

data class SyncMergeResult(
    val backup: Backup,
    val cursor: String?,
)

data class SyncPairingInfo(
    val host: String,
    val apiKey: String,
    val protocolVersion: Int = 2,
    val deviceName: String? = null,
)

@Serializable
data class SyncNoteRecord(
    val sourceId: Long,
    val mangaUrl: String,
    val body: String,
    val updatedAtMs: Long,
)

@Serializable
data class SyncPageBookmarkRecord(
    val sourceId: Long,
    val mangaUrl: String,
    val chapterUrl: String,
    val pageIndex: Int,
    val label: String = "",
    val updatedAtMs: Long,
)

@Serializable
data class SyncReadingListRecord(
    val id: String,
    val name: String,
    val seriesKeys: List<String>,
    val updatedAtMs: Long,
)

class SyncYomiV2Client(
    baseClient: OkHttpClient,
    private val json: Json = DefaultJson,
    private val protoBuf: ProtoBuf = BackupProtoBuf,
) {
    private val client: OkHttpClient =
        baseClient
            .newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

    fun probeCapabilities(
        host: String,
        apiKey: String,
    ): SyncCapabilities {
        val url = buildEndpoint(host, "api", "sync", "v2", "capabilities")
        val request =
            Request
                .Builder()
                .url(url)
                .header(HEADER_API_KEY, apiKey)
                .get()
                .build()
        return client.newCall(request).execute().use { response ->
            rejectRedirects(response.code, response.header("Location"))
            if (!response.isSuccessful) {
                throw IOException("SyncYomi v2 capability probe failed with HTTP ${response.code}")
            }
            val body = response.body?.string().orEmpty()
            json.decodeFromString(SyncCapabilities.serializer(), body)
        }
    }

    fun pushDeletions(
        host: String,
        apiKey: String,
        deletions: List<SyncDeletion>,
        cursor: String? = null,
    ): SyncDeletionResult {
        val url = buildEndpoint(host, "api", "sync", "v2", "deletions")
        val payload = json.encodeToString(SyncDeletionBatch.serializer(), SyncDeletionBatch(deletions))
        val requestBuilder =
            Request
                .Builder()
                .url(url)
                .header(HEADER_API_KEY, apiKey)
                .post(payload.toRequestBody(MEDIA_TYPE_JSON))
        if (!cursor.isNullOrBlank()) {
            requestBuilder.header(HEADER_SYNC_CURSOR, cursor)
        }
        return client.newCall(requestBuilder.build()).execute().use { response ->
            rejectRedirects(response.code, response.header("Location"))
            if (!response.isSuccessful) {
                throw IOException("SyncYomi v2 deletions push failed with HTTP ${response.code}")
            }
            val body = response.body?.string().orEmpty()
            val parsed =
                if (body.isNotBlank()) {
                    json.decodeFromString(SyncDeletionResult.serializer(), body)
                } else {
                    SyncDeletionResult(accepted = deletions.size)
                }
            val responseCursor = response.header(HEADER_SYNC_CURSOR) ?: parsed.cursor
            parsed.copy(cursor = responseCursor)
        }
    }

    fun merge(
        host: String,
        apiKey: String,
        backup: Backup,
        cursor: String? = null,
    ): SyncMergeResult {
        val url = buildEndpoint(host, "api", "sync", "v2", "merge")
        val streamingBody =
            object : RequestBody() {
                override fun contentType() = MEDIA_TYPE_PROTOBUF

                override fun contentLength(): Long = -1L

                override fun writeTo(sink: BufferedSink) {
                    val nonClosingSink =
                        object : okio.ForwardingSink(sink) {
                            override fun close() {
                                flush()
                            }
                        }
                    GzipSink(nonClosingSink).buffer().use { gzipped ->
                        val writer = BackupWriter(gzipped, protoBuf)
                        backup.backupManga.forEach(writer::writeEntry)
                        writer.writeMetadata(backup.copy(backupManga = emptyList()))
                        gzipped.flush()
                    }
                }
            }
        val requestBuilder =
            Request
                .Builder()
                .url(url)
                .header(HEADER_API_KEY, apiKey)
                .header("Content-Encoding", "gzip")
                .header("Accept-Encoding", "gzip")
                .post(streamingBody)
        if (!cursor.isNullOrBlank()) {
            requestBuilder.header(HEADER_SYNC_CURSOR, cursor)
        }
        return client.newCall(requestBuilder.build()).execute().use { response ->
            rejectRedirects(response.code, response.header("Location"))
            if (!response.isSuccessful) {
                throw IOException("SyncYomi v2 merge failed with HTTP ${response.code}")
            }
            val nextCursor = response.header(HEADER_SYNC_CURSOR)
            val responseBody = response.body ?: throw IOException("Empty response body from SyncYomi v2 merge")
            val rawSource = responseBody.source()
            val isGzipHeader = response.header("Content-Encoding").equals("gzip", ignoreCase = true)
            val isGzipMagic =
                rawSource.peek().let { peeked ->
                    peeked.request(2) && peeked.readShort().toInt() == 0x1f8b
                }
            val decodedSource =
                if (isGzipHeader || isGzipMagic) {
                    rawSource.gzip().buffer()
                } else {
                    rawSource
                }
            val merged =
                decodedSource.use { source ->
                    if (source.exhausted()) {
                        Backup()
                    } else {
                        val reader = BackupReader(source, protoBuf)
                        val entries = mutableListOf<BackupManga>()
                        while (reader.nextEntry()) {
                            entries += reader.readEntry()
                        }
                        reader.readMetadata().copy(backupManga = entries)
                    }
                }
            SyncMergeResult(backup = merged, cursor = nextCursor)
        }
    }

    fun encodeNoteItem(record: SyncNoteRecord): BackupExtensionItem =
        BackupExtensionItem(
            namespace = BackupExtensionItem.NAMESPACE_NOTE,
            key = "${record.sourceId}:${record.mangaUrl}",
            updatedAtMs = record.updatedAtMs,
            payload = json.encodeToString(SyncNoteRecord.serializer(), record).toByteArray(StandardCharsets.UTF_8),
        )

    fun encodePageBookmarkItem(record: SyncPageBookmarkRecord): BackupExtensionItem =
        BackupExtensionItem(
            namespace = BackupExtensionItem.NAMESPACE_PAGE_BOOKMARK,
            key = "${record.sourceId}:${record.mangaUrl}:${record.chapterUrl}:${record.pageIndex}",
            updatedAtMs = record.updatedAtMs,
            payload = json.encodeToString(SyncPageBookmarkRecord.serializer(), record).toByteArray(StandardCharsets.UTF_8),
        )

    fun encodeReadingListItem(record: SyncReadingListRecord): BackupExtensionItem =
        BackupExtensionItem(
            namespace = BackupExtensionItem.NAMESPACE_READING_LIST,
            key = record.id,
            updatedAtMs = record.updatedAtMs,
            payload = json.encodeToString(SyncReadingListRecord.serializer(), record).toByteArray(StandardCharsets.UTF_8),
        )

    fun decodeNotes(items: List<BackupExtensionItem>): List<SyncNoteRecord> =
        items
            .filter { it.namespace == BackupExtensionItem.NAMESPACE_NOTE }
            .map { json.decodeFromString(SyncNoteRecord.serializer(), it.payload.toString(StandardCharsets.UTF_8)) }

    fun decodePageBookmarks(items: List<BackupExtensionItem>): List<SyncPageBookmarkRecord> =
        items
            .filter { it.namespace == BackupExtensionItem.NAMESPACE_PAGE_BOOKMARK }
            .map { json.decodeFromString(SyncPageBookmarkRecord.serializer(), it.payload.toString(StandardCharsets.UTF_8)) }

    fun decodeReadingLists(items: List<BackupExtensionItem>): List<SyncReadingListRecord> =
        items
            .filter { it.namespace == BackupExtensionItem.NAMESPACE_READING_LIST }
            .map { json.decodeFromString(SyncReadingListRecord.serializer(), it.payload.toString(StandardCharsets.UTF_8)) }

    private fun buildEndpoint(
        host: String,
        vararg segments: String,
    ) = host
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
        const val SCHEME_AKAREAD = "akaread-sync"
        const val SCHEME_SYNCYOMI = "syncyomi"
        const val HEADER_API_KEY = "X-API-Key"
        const val HEADER_SYNC_CURSOR = "X-Sync-Cursor"

        private val MEDIA_TYPE_JSON = "application/json; charset=utf-8".toMediaType()
        private val MEDIA_TYPE_PROTOBUF = "application/x-protobuf".toMediaType()
        private val DefaultJson =
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }

        fun buildPairingUri(
            info: SyncPairingInfo,
            scheme: String = SCHEME_AKAREAD,
        ): String {
            require(scheme == SCHEME_AKAREAD || scheme == SCHEME_SYNCYOMI) {
                "Unsupported sync pairing scheme: $scheme"
            }
            val normalizedHost = info.host.trim().trimEnd('/')
            require(normalizedHost.toHttpUrlOrNull() != null) { "Invalid sync host URL: ${info.host}" }
            require(info.apiKey.isNotBlank()) { "API key must not be blank" }
            val params =
                buildList {
                    add("host=${encodeQueryParam(normalizedHost)}")
                    add("key=${encodeQueryParam(info.apiKey.trim())}")
                    add("v=${info.protocolVersion}")
                    info.deviceName?.takeIf { it.isNotBlank() }?.let {
                        add("device=${encodeQueryParam(it.trim())}")
                    }
                }
            return "$scheme://pair?${params.joinToString("&")}"
        }

        fun parsePairingUri(rawUri: String): SyncPairingInfo {
            val uri =
                try {
                    URI(rawUri.trim())
                } catch (e: Exception) {
                    throw IllegalArgumentException("Malformed pairing URI", e)
                }
            val scheme = uri.scheme?.lowercase()
            require(scheme == SCHEME_AKAREAD || scheme == SCHEME_SYNCYOMI) {
                "Unsupported sync pairing scheme: $scheme"
            }
            val params = parseQueryParams(uri.rawQuery.orEmpty())
            val host =
                (params["host"] ?: params["url"])
                    ?.trim()
                    ?.trimEnd('/')
                    ?: throw IllegalArgumentException("Missing host parameter in pairing URI")
            val parsedHost =
                host.toHttpUrlOrNull()
                    ?: throw IllegalArgumentException("Invalid host URL in pairing URI: $host")
            require(parsedHost.scheme == "http" || parsedHost.scheme == "https") {
                "Host URL must use http or https"
            }
            val apiKey =
                (params["key"] ?: params["apiKey"] ?: params["api_key"])
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?: throw IllegalArgumentException("Missing API key in pairing URI")
            val version = params["v"]?.toIntOrNull() ?: params["version"]?.toIntOrNull() ?: 2
            val device = params["device"]?.trim()?.takeIf { it.isNotBlank() }
            return SyncPairingInfo(
                host = host,
                apiKey = apiKey,
                protocolVersion = version,
                deviceName = device,
            )
        }

        private fun encodeQueryParam(value: String): String =
            URLEncoder.encode(value, StandardCharsets.UTF_8.name())

        private fun parseQueryParams(rawQuery: String): Map<String, String> {
            if (rawQuery.isBlank()) return emptyMap()
            val result = LinkedHashMap<String, String>()
            rawQuery.split('&').forEach { pair ->
                if (pair.isBlank()) return@forEach
                val idx = pair.indexOf('=')
                val key =
                    if (idx >= 0) {
                        URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8.name())
                    } else {
                        URLDecoder.decode(pair, StandardCharsets.UTF_8.name())
                    }
                val value =
                    if (idx >= 0) {
                        URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8.name())
                    } else {
                        ""
                    }
                result[key] = value
            }
            return result
        }
    }
}
