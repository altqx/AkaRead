package app.akaread.data.track.kavita

import app.akaread.data.database.models.Track
import app.akaread.data.track.model.TrackSearch
import app.akaread.di.AppGraph
import app.akaread.util.system.withIOContext
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.await
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.parseAs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import timber.log.Timber
import java.io.IOException
import java.net.SocketTimeoutException

class KavitaApi internal constructor(
    private val client: OkHttpClient,
    interceptor: Interceptor?,
    private val jsonProvider: () -> Json,
) {
    constructor(
        client: OkHttpClient,
        interceptor: KavitaInterceptor,
    ) : this(
        client = client,
        interceptor = interceptor,
        jsonProvider = { AppGraph.get().json },
    )

    private val json: Json by lazy { jsonProvider() }

    private val authClient =
        client
            .newBuilder()
            .dns(Dns.SYSTEM)
            .apply {
                if (interceptor != null) {
                    addInterceptor(interceptor)
                }
            }.build()

    fun getApiFromUrl(url: String): String = url.split("/api/").first() + "/api"

    /*
     * Uses url to compare against each source APIURL's to get the correct custom source preference.
     * Now having source preference we can do getString("APIKEY")
     * Authenticates to get the token
     * Saves the token in the var jwtToken
     */
    fun getNewToken(
        apiUrl: String,
        apiKey: String,
    ): String? {
        val request =
            POST(
                "$apiUrl/Plugin/authenticate?apiKey=$apiKey&pluginName=Tachiyomi-Kavita",
                body = "{}".toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull()),
            )
        val statusCode =
            try {
                client.newCall(request).execute().use {
                    if (it.code == 200) {
                        return with(json) { it.parseAs<AuthenticationDto>().token }
                    }
                    it.code
                }
            } catch (e: SocketTimeoutException) {
                Timber.w(
                    "Could not fetch JWT token. Probably due to connectivity issue or the url '$apiUrl' is not available, skipping",
                )
                return null
            } catch (e: Exception) {
                Timber.e(e, "Unhandled exception fetching JWT token for url: '$apiUrl'")
                throw (e as? IOException ?: IOException(e))
            }

        when (statusCode) {
            401 -> {
                Timber.w("Unauthorized / api key not valid: Cleaned api URL: $apiUrl, Api key is empty: ${apiKey.isEmpty()}")
                throw IOException("Unauthorized / api key not valid")
            }
            500 -> {
                Timber.w("Error fetching JWT token. Cleaned api URL: $apiUrl, Api key is empty: ${apiKey.isEmpty()}")
                throw IOException("Error fetching JWT token")
            }
            else -> return null
        }
    }

    private fun getApiVolumesUrl(url: String): String = "${getApiFromUrl(url)}/Series/volumes?seriesId=${getIdFromUrl(url)}"

    // Strips serie id from URL
    private fun getIdFromUrl(url: String): Int = url.substringAfterLast("/").toInt()

    private suspend fun getTotalChapters(url: String): Int {
        val requestUrl = getApiVolumesUrl(url)
        try {
            val listVolumeDto =
                authClient.newCall(GET(requestUrl)).await().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("HTTP ${response.code} fetching total chapters")
                    }
                    with(json) { response.parseAs<List<VolumeDto>>() }
                }
            return computeTotalChapters(listVolumeDto)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "Exception fetching Total Chapters. Request:$requestUrl")
            throw e
        }
    }

    private suspend fun getLatestChapterRead(url: String): Float {
        val serieId = getIdFromUrl(url)
        val requestUrl = "${getApiFromUrl(url)}/Tachiyomi/latest-chapter?seriesId=$serieId"
        try {
            authClient.newCall(GET(requestUrl)).await().use {
                if (it.code == 200) {
                    return with(json) {
                        parseChapterNumber(it.parseAs<ChapterDto>().number) ?: 0F
                    }
                }
                if (it.code == 204) {
                    return 0F
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "Exception getting latest chapter read. Could not get itemRequest: $requestUrl")
            throw e
        }
        return 0F
    }

    suspend fun getTrackSearch(url: String): TrackSearch =
        withIOContext {
            try {
                val (serieDto, totalChapters, latestChapterRead) =
                    coroutineScope {
                        val seriesDeferred =
                            async {
                                with(json) {
                                    authClient
                                        .newCall(GET(url))
                                        .awaitSuccess()
                                        .parseAs<SeriesDto>()
                                }
                            }
                        val totalChaptersDeferred = async { getTotalChapters(url) }
                        val latestChapterDeferred = async { getLatestChapterRead(url) }
                        Triple(
                            seriesDeferred.await(),
                            totalChaptersDeferred.await(),
                            latestChapterDeferred.await(),
                        )
                    }

                serieDto.toTrack().apply {
                    cover_url = serieDto.thumbnail_url.orEmpty()
                    tracking_url = url
                    total_chapters = totalChapters

                    title = serieDto.name
                    status =
                        when (serieDto.pagesRead) {
                            serieDto.pages -> Kavita.COMPLETED
                            0 -> Kavita.UNREAD
                            else -> Kavita.READING
                        }
                    last_chapter_read = latestChapterRead
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Could not get item: $url")
                throw e
            }
        }

    suspend fun updateProgress(track: Track): Track {
        val requestUrl = "${getApiFromUrl(
            track.tracking_url,
        )}/Tachiyomi/mark-chapter-until-as-read?seriesId=${getIdFromUrl(track.tracking_url)}&chapterNumber=${track.last_chapter_read}"
        authClient
            .newCall(POST(requestUrl, body = "{}".toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())))
            .awaitSuccess()
            .close()
        return getTrackSearch(track.tracking_url).apply {
            id = track.id
            manga_id = track.manga_id
        }
    }

    companion object {
        internal fun parseChapterNumber(raw: String?): Float? {
            val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val normalized = trimmed.replace(",", ".")
            normalized.toFloatOrNull()?.let { return it }
            return normalized
                .split("-")
                .mapNotNull { it.trim().toFloatOrNull() }
                .maxOrNull()
        }

        internal fun computeTotalChapters(volumes: List<VolumeDto>): Int {
            var volumeNumber = 0
            var maxChapterNumber = 0
            for (volume in volumes) {
                val maxInVolume =
                    volume.chapters
                        .mapNotNull { parseChapterNumber(it.number) }
                        .maxOrNull()
                        ?: continue
                if (maxInVolume == 0f) {
                    volumeNumber++
                } else if (maxChapterNumber < maxInVolume) {
                    maxChapterNumber = maxInVolume.toInt()
                }
            }
            return maxOf(maxChapterNumber, volumeNumber)
        }
    }
}
