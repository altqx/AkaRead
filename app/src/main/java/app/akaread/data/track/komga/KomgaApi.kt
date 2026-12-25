package app.akaread.data.track.komga

import app.akaread.data.database.models.Track
import app.akaread.data.track.TrackManager
import app.akaread.data.track.model.TrackSearch
import app.akaread.di.AppGraph
import app.akaread.util.system.withIOContext
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.parseAs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import timber.log.Timber

const val READLIST_API = "/api/v1/readlists"

class KomgaApi internal constructor(
    private val client: OkHttpClient,
    private val jsonProvider: () -> Json,
) {
    constructor(client: OkHttpClient) : this(client = client, jsonProvider = { AppGraph.get().json })

    private val json: Json by lazy { jsonProvider() }

    suspend fun getTrackSearch(url: String): TrackSearch =
        withIOContext {
            try {
                val (track, progress) =
                    coroutineScope {
                        val trackDeferred =
                            async {
                                with(json) {
                                    if (url.contains(READLIST_API)) {
                                        client
                                            .newCall(GET(url))
                                            .awaitSuccess()
                                            .parseAs<ReadListDto>()
                                            .toTrack()
                                    } else {
                                        client
                                            .newCall(GET(url))
                                            .awaitSuccess()
                                            .parseAs<SeriesDto>()
                                            .toTrack()
                                    }
                                }
                            }
                        val progressDeferred =
                            async {
                                with(json) {
                                    client
                                        .newCall(
                                            GET(
                                                "${
                                                    url.replace(
                                                        "/api/v1/series/",
                                                        "/api/v2/series/",
                                                    )
                                                }/read-progress/tachiyomi",
                                            ),
                                        ).awaitSuccess()
                                        .let {
                                            if (url.contains("/api/v1/series/")) {
                                                it.parseAs<ReadProgressV2Dto>()
                                            } else {
                                                it.parseAs<ReadProgressDto>().toV2()
                                            }
                                        }
                                }
                            }
                        trackDeferred.await() to progressDeferred.await()
                    }
                track.apply {
                    cover_url = "$url/thumbnail"
                    tracking_url = url
                    total_chapters = progress.maxNumberSort.toInt()
                    status =
                        when (progress.booksCount) {
                            progress.booksUnreadCount -> Komga.UNREAD
                            progress.booksReadCount -> Komga.COMPLETED
                            else -> Komga.READING
                        }
                    last_chapter_read = progress.lastReadContinuousNumberSort
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Could not get item: $url")
                throw e
            }
        }

    suspend fun updateProgress(track: Track): Track {
        val payload =
            if (track.tracking_url.contains("/api/v1/series/")) {
                json.encodeToString(ReadProgressUpdateV2Dto(track.last_chapter_read))
            } else {
                json.encodeToString(ReadProgressUpdateDto(track.last_chapter_read.toInt()))
            }
        client
            .newCall(
                Request
                    .Builder()
                    .url("${track.tracking_url.replace("/api/v1/series/", "/api/v2/series/")}/read-progress/tachiyomi")
                    .put(payload.toRequestBody("application/json".toMediaType()))
                    .build(),
            ).awaitSuccess()
            .close()
        return getTrackSearch(track.tracking_url).apply {
            id = track.id
            manga_id = track.manga_id
        }
    }

    private fun SeriesDto.toTrack(): TrackSearch =
        TrackSearch.create(TrackManager.KOMGA).also {
            it.title = metadata.title
            it.summary = metadata.summary
            it.publishing_status = metadata.status
        }

    private fun ReadListDto.toTrack(): TrackSearch =
        TrackSearch.create(TrackManager.KOMGA).also {
            it.title = name
        }
}
