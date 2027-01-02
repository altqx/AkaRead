package app.akaread.data.track.yamtrack

import android.content.Context
import android.graphics.Color
import androidx.annotation.StringRes
import app.akaread.R
import app.akaread.data.database.models.Track
import app.akaread.data.track.TrackService
import app.akaread.data.track.model.TrackSearch
import app.akaread.data.track.updateNewTrackInfo
import app.akaread.di.fromAppGraph
import eu.kanade.tachiyomi.network.HttpException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import okhttp3.Dns
import okhttp3.OkHttpClient
import java.io.IOException
import java.util.Locale

class Yamtrack(
    private val context: Context,
    id: Int,
) : TrackService(id) {
    companion object {
        const val PLANNING = 0
        const val READING = 1
        const val PAUSED = 2
        const val COMPLETED = 3
        const val DROPPED = 4

        val STATUS_LIST = listOf(READING, COMPLETED, PAUSED, DROPPED, PLANNING)

        val SCORE_LIST: List<String> =
            listOf("-") +
                (1..100).map { tenths ->
                    String.format(Locale.US, "%.1f", tenths / 10f)
                }
    }

    private val json: Json by fromAppGraph { it.json }

    private val interceptor by lazy {
        YamtrackInterceptor(
            tokenProvider = { getPassword() },
            onUnauthorized = { markAuthExpired() },
        )
    }

    override val client: OkHttpClient by lazy {
        networkService.client
            .newBuilder()
            .dns(Dns.SYSTEM)
            .addInterceptor(interceptor)
            .build()
    }

    val api by lazy {
        YamtrackApi(
            client = client,
            baseUrlProvider = { getUsername() },
            json = json,
        )
    }

    override val supportsReadingDates: Boolean = true

    override fun canRemoveFromService(): Boolean = true

    @StringRes
    override fun nameRes(): Int = R.string.couch_yamtrack

    override fun getLogo(): Int = R.drawable.ic_tracker_yamtrack

    override fun getTrackerColor(): Int = Color.rgb(79, 70, 229)

    override fun getLogoColor(): Int = Color.rgb(30, 27, 75)

    override fun getStatusList(): List<Int> = STATUS_LIST

    override fun isCompletedStatus(index: Int): Boolean = getStatusList()[index] == COMPLETED

    override fun completedStatus(): Int = COMPLETED

    override fun readingStatus(): Int = READING

    override fun planningStatus(): Int = PLANNING

    override fun getStatus(status: Int): String =
        with(context) {
            when (status) {
                PLANNING -> getString(R.string.plan_to_read)
                READING -> getString(R.string.reading)
                PAUSED -> getString(R.string.on_hold)
                COMPLETED -> getString(R.string.completed)
                DROPPED -> getString(R.string.dropped)
                else -> ""
            }
        }

    override fun getGlobalStatus(status: Int): String = getStatus(status)

    override fun getScoreList(): List<String> = SCORE_LIST

    override fun indexToScore(index: Int): Float =
        if (index <= 0 || index >= SCORE_LIST.size) 0f else SCORE_LIST[index].toFloat()

    override fun displayScore(track: Track): String =
        if (track.score <= 0f) "-" else String.format(Locale.US, "%.1f", track.score)

    override suspend fun add(track: Track): Track {
        updateNewTrackInfo(track)
        val target = resolveTargetOrManual(track)
        val created =
            api.trackMedia(
                YamtrackTrackMediaRequest(
                    source = target.source,
                    mediaId = target.mediaId.takeUnless { target.source == YamtrackApi.SOURCE_MANUAL && it == MANUAL_PLACEHOLDER_ID },
                    title = track.title.takeIf { target.source == YamtrackApi.SOURCE_MANUAL && it.isNotBlank() },
                    status = track.status,
                    progress = track.last_chapter_read.toInt().coerceAtLeast(0),
                    score = track.score.takeIf { it > 0f },
                    startDate = YamtrackApi.formatIsoDate(track.started_reading_date),
                    endDate = YamtrackApi.formatIsoDate(track.finished_reading_date),
                ),
            )
        val resolvedSource = created.item?.source?.takeIf { it.isNotBlank() } ?: target.source
        val resolvedMediaId = created.item?.mediaId?.takeIf { it.isNotBlank() } ?: target.mediaId
        track.media_id = YamtrackApi.stableRemoteId(resolvedSource, resolvedMediaId)
        track.tracking_url = api.trackingUrl(resolvedSource, resolvedMediaId)
        applyMediaResponse(track, created)
        return track
    }

    override suspend fun update(
        track: Track,
        setToRead: Boolean,
    ): Track {
        updateTrackStatus(track, setToRead, setToComplete = true, mustReadToComplete = true)
        val target =
            YamtrackApi.parseTrackingTarget(track.tracking_url)
                ?: throw IOException("Missing Yamtrack source/media_id in tracking URL")
        val updated =
            api.updateMedia(
                source = target.source,
                mediaId = target.mediaId,
                payload =
                    YamtrackPatchMangaRequest(
                        status = track.status,
                        progress = track.last_chapter_read.toInt().coerceAtLeast(0),
                        score = track.score.takeIf { it > 0f },
                        startDate = YamtrackApi.formatIsoDate(track.started_reading_date),
                        endDate = YamtrackApi.formatIsoDate(track.finished_reading_date),
                    ),
            )
        applyCompleteMedia(track, updated)
        return track
    }

    override suspend fun bind(track: Track): Track {
        val target = resolveTargetOrManual(track)
        if (target.source == YamtrackApi.SOURCE_MANUAL && target.mediaId == MANUAL_PLACEHOLDER_ID) {
            return add(track)
        }
        val remote =
            try {
                api.getMedia(target.source, target.mediaId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                if (e.code == 404) null else throw e
            }
        return if (remote != null && remote.tracked) {
            applyCompleteMedia(track, remote)
            update(track)
        } else {
            add(track)
        }
    }

    override suspend fun search(query: String): List<TrackSearch> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val remoteResults =
            api.search(trimmed).map { item ->
                TrackSearch.create(id).apply {
                    media_id = YamtrackApi.stableRemoteId(item.source, item.mediaId)
                    title = item.title
                    cover_url = item.image.orEmpty()
                    tracking_url = api.trackingUrl(item.source, item.mediaId)
                    publishing_type = item.source
                }
            }
        val manualFallback =
            TrackSearch.create(id).apply {
                media_id = YamtrackApi.stableRemoteId(YamtrackApi.SOURCE_MANUAL, trimmed)
                title = trimmed
                tracking_url = api.trackingUrl(YamtrackApi.SOURCE_MANUAL, MANUAL_PLACEHOLDER_ID)
                publishing_type = context.getString(R.string.couch_yamtrack_manual_entry)
            }
        return remoteResults + manualFallback
    }

    override suspend fun resolveByRemoteId(remoteId: String): TrackSearch? {
        val trimmed = remoteId.trim()
        val delimiter = if ('/' in trimmed) '/' else ':'
        val parts = trimmed.split(delimiter, limit = 2)
        if (parts.size != 2 || parts[0].isBlank() || parts[1].isBlank()) return null
        val remote = api.getMedia(parts[0], parts[1])
        return TrackSearch.create(id).apply {
            media_id = YamtrackApi.stableRemoteId(remote.source, remote.mediaId)
            title = remote.title
            cover_url = remote.image.orEmpty()
            summary = remote.synopsis.orEmpty()
            total_chapters = YamtrackApi.normalizeTotalChapters(remote.maxProgress)
            tracking_url = api.trackingUrl(remote.source, remote.mediaId)
            publishing_type = remote.source
        }
    }

    override suspend fun refresh(track: Track): Track {
        val target =
            YamtrackApi.parseTrackingTarget(track.tracking_url)
                ?: throw IOException("Missing Yamtrack source/media_id in tracking URL")
        val remote = api.getMedia(target.source, target.mediaId)
        applyCompleteMedia(track, remote)
        return track
    }

    override suspend fun removeFromService(track: Track): Boolean {
        val target = YamtrackApi.parseTrackingTarget(track.tracking_url) ?: return false
        return api.deleteMedia(target.source, target.mediaId)
    }

    override suspend fun login(
        username: String,
        password: String,
    ) {
        val normalizedHost = api.verifyCredentials(username, password)
        saveCredentials(normalizedHost, password.trim())
        saveDisplayUsername(normalizedHost.removePrefix("https://").removePrefix("http://"))
        clearAuthExpired()
    }

    private fun resolveTargetOrManual(track: Track): YamtrackTarget =
        YamtrackApi.parseTrackingTarget(track.tracking_url)
            ?: YamtrackTarget(YamtrackApi.SOURCE_MANUAL, MANUAL_PLACEHOLDER_ID)

    private fun applyCompleteMedia(
        track: Track,
        media: YamtrackCompleteMedia,
    ) {
        if (media.title.isNotBlank()) {
            track.title = media.title
        }
        track.total_chapters = YamtrackApi.normalizeTotalChapters(media.maxProgress)
        val latest = media.consumptions.firstOrNull() ?: return
        latest.status?.let { track.status = it }
        latest.progress?.let { track.last_chapter_read = it.toFloat() }
        track.score = latest.score ?: 0f
        track.started_reading_date = YamtrackApi.parseIsoDate(latest.startDate)
        track.finished_reading_date = YamtrackApi.parseIsoDate(latest.endDate)
    }

    private fun applyMediaResponse(
        track: Track,
        response: YamtrackMediaResponse,
    ) {
        response.status?.let { track.status = it }
        response.progress?.let { track.last_chapter_read = it.toFloat() }
        track.score = response.score ?: track.score
        val parsedStart = YamtrackApi.parseIsoDate(response.startDate)
        if (parsedStart > 0L) track.started_reading_date = parsedStart
        val parsedEnd = YamtrackApi.parseIsoDate(response.endDate)
        if (parsedEnd > 0L) track.finished_reading_date = parsedEnd
    }
}

private const val MANUAL_PLACEHOLDER_ID = "new"
