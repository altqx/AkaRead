package app.akaread.data.track.yamtrack

import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset

data class YamtrackTarget(
    val source: String,
    val mediaId: String,
)

class YamtrackApi(
    private val client: OkHttpClient,
    private val baseUrlProvider: () -> String,
    private val json: Json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        },
) {
    suspend fun verifyCredentials(
        rawHostUrl: String,
        apiToken: String,
    ): String {
        val baseUrl = normalizeBaseUrl(rawHostUrl)
        val trimmedToken = apiToken.trim()
        require(trimmedToken.isNotEmpty()) { "API token must not be empty" }

        val url =
            baseUrl
                .toHttpUrl()
                .newBuilder()
                .addPathSegments("api/v1/statistics/")
                .build()
        val request =
            Request
                .Builder()
                .url(url)
                .header("Authorization", "Bearer $trimmedToken")
                .header("Accept", "application/json")
                .get()
                .build()
        client.newCall(request).awaitSuccess().use { }
        return baseUrl
    }

    suspend fun search(
        query: String,
        limit: Int = 20,
    ): List<YamtrackSearchMedia> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val url =
            apiBaseUrl()
                .newBuilder()
                .addPathSegments("api/v1/search/manga/")
                .addQueryParameter("search", trimmed)
                .addQueryParameter("limit", limit.coerceIn(1, 200).toString())
                .addQueryParameter("offset", "0")
                .build()
        val request = Request.Builder().url(url).get().build()
        val body = client.newCall(request).awaitSuccess().use { it.body.string() }
        return json.decodeFromString<YamtrackSearchResponse>(body).results
    }

    suspend fun getMedia(
        source: String,
        mediaId: String,
    ): YamtrackCompleteMedia {
        val url = mediaItemUrl(source, mediaId)
        val request = Request.Builder().url(url).get().build()
        val body = client.newCall(request).awaitSuccess().use { it.body.string() }
        return json.decodeFromString(body)
    }

    suspend fun trackMedia(payload: YamtrackTrackMediaRequest): YamtrackMediaResponse {
        val url =
            apiBaseUrl()
                .newBuilder()
                .addPathSegments("api/v1/media/manga/")
                .build()
        val body = json.encodeToString(payload).toRequestBody(JSON_MEDIA_TYPE)
        val request = Request.Builder().url(url).post(body).build()
        val responseBody = client.newCall(request).awaitSuccess().use { it.body.string() }
        return json.decodeFromString(responseBody)
    }

    suspend fun updateMedia(
        source: String,
        mediaId: String,
        payload: YamtrackPatchMangaRequest,
    ): YamtrackCompleteMedia {
        val url = mediaItemUrl(source, mediaId)
        val body = json.encodeToString(payload).toRequestBody(JSON_MEDIA_TYPE)
        val request = Request.Builder().url(url).patch(body).build()
        val responseBody = client.newCall(request).awaitSuccess().use { it.body.string() }
        return json.decodeFromString(responseBody)
    }

    suspend fun deleteMedia(
        source: String,
        mediaId: String,
    ): Boolean {
        val url = mediaItemUrl(source, mediaId)
        val request = Request.Builder().url(url).delete().build()
        client.newCall(request).awaitSuccess().use { }
        return true
    }

    internal fun mediaItemUrl(
        source: String,
        mediaId: String,
    ): HttpUrl {
        val cleanSource = source.trim()
        val cleanMediaId = mediaId.trim()
        require(cleanSource.isNotEmpty() && cleanMediaId.isNotEmpty()) {
            "Yamtrack source and media_id must not be blank"
        }
        return apiBaseUrl()
            .newBuilder()
            .addPathSegment("api")
            .addPathSegment("v1")
            .addPathSegment("media")
            .addPathSegment("manga")
            .addPathSegment(cleanSource)
            .addPathSegment(cleanMediaId)
            .addPathSegment("")
            .build()
    }

    fun trackingUrl(
        source: String,
        mediaId: String,
    ): String {
        val base = normalizeBaseUrl(baseUrlProvider())
        return base
            .toHttpUrl()
            .newBuilder()
            .addPathSegment("media")
            .addPathSegment("manga")
            .addPathSegment(source.trim())
            .addPathSegment(mediaId.trim())
            .build()
            .toString()
    }

    private fun apiBaseUrl(): HttpUrl {
        val raw = baseUrlProvider()
        if (raw.isBlank()) throw IOException("Yamtrack host URL is not configured")
        return normalizeBaseUrl(raw).toHttpUrl()
    }

    companion object {
        const val SOURCE_MANUAL = "manual"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun normalizeBaseUrl(raw: String): String {
            val trimmed = raw.trim()
            val parsed =
                trimmed.toHttpUrlOrNull()
                    ?: throw IllegalArgumentException("Invalid Yamtrack URL: must start with http:// or https://")
            require(parsed.scheme == "http" || parsed.scheme == "https") {
                "Unsupported Yamtrack URL scheme: ${parsed.scheme}"
            }
            require(parsed.username.isEmpty() && parsed.password.isEmpty()) {
                "Yamtrack URL must not embed credentials"
            }
            val segments = parsed.pathSegments.filter { it.isNotEmpty() }.toMutableList()
            if (segments.size >= 2 &&
                segments[segments.size - 2].equals("api", ignoreCase = true) &&
                segments[segments.size - 1].equals("v1", ignoreCase = true)
            ) {
                segments.removeAt(segments.lastIndex)
                segments.removeAt(segments.lastIndex)
            }
            val rebuilt =
                parsed
                    .newBuilder()
                    .query(null)
                    .fragment(null)
                    .encodedPath("/")
                    .apply { segments.forEach(::addPathSegment) }
                    .build()
                    .toString()
            return rebuilt.trimEnd('/')
        }

        fun stableRemoteId(
            source: String,
            mediaId: String,
        ): Long {
            val digest =
                MessageDigest
                    .getInstance("SHA-256")
                    .digest("${source.trim().lowercase()}:${mediaId.trim()}".toByteArray(Charsets.UTF_8))
            val raw = ByteBuffer.wrap(digest, 0, Long.SIZE_BYTES).long
            val positive = raw and Long.MAX_VALUE
            return if (positive == 0L) 1L else positive
        }

        fun parseTrackingTarget(trackingUrl: String): YamtrackTarget? {
            val parsed = trackingUrl.trim().toHttpUrlOrNull() ?: return null
            val segments = parsed.pathSegments.filter { it.isNotEmpty() }
            for (i in 0 until segments.size) {
                if (segments[i] == "media" && i + 3 < segments.size && segments[i + 1] == "manga") {
                    return YamtrackTarget(source = segments[i + 2], mediaId = segments[i + 3])
                }
                if (segments[i] == "details" && i + 3 < segments.size && segments[i + 2] == "manga") {
                    return YamtrackTarget(source = segments[i + 1], mediaId = segments[i + 3])
                }
            }
            return null
        }

        fun normalizeTotalChapters(maxProgress: Int?): Int =
            if (maxProgress == null || maxProgress <= 1) 0 else maxProgress

        fun formatIsoDate(epochMs: Long): String? {
            if (epochMs <= 0L) return null
            return Instant.ofEpochMilli(epochMs).atZone(ZoneOffset.UTC).toLocalDate().toString()
        }

        fun parseIsoDate(raw: String?): Long {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return 0L
            return runCatching {
                LocalDate.parse(trimmed.take(10)).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            }.recoverCatching {
                OffsetDateTime.parse(trimmed).toInstant().toEpochMilli()
            }.recoverCatching {
                Instant.parse(trimmed).toEpochMilli()
            }.getOrDefault(0L)
        }
    }
}
