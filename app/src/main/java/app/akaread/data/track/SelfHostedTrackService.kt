package app.akaread.data.track

import android.content.Context
import androidx.annotation.StringRes
import app.akaread.R
import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.Track
import app.akaread.data.track.model.TrackSearch
import kotlinx.coroutines.CancellationException

abstract class SelfHostedTrackService(
    protected val context: Context,
    id: Int,
) : TrackService(id),
    EnhancedTrackService {
    @StringRes
    protected open fun readingStatusRes(): Int = R.string.reading

    protected abstract suspend fun fetchTrackSearch(url: String): TrackSearch

    protected abstract suspend fun pushProgress(track: Track): Track

    override fun getStatusList() = listOf(UNREAD, READING, COMPLETED)

    override fun isCompletedStatus(index: Int): Boolean = getStatusList()[index] == COMPLETED

    override fun getStatus(status: Int): String =
        with(context) {
            when (status) {
                UNREAD -> getString(R.string.unread)
                READING -> getString(readingStatusRes())
                COMPLETED -> getString(R.string.completed)
                else -> ""
            }
        }

    override fun getGlobalStatus(status: Int): String =
        with(context) {
            when (status) {
                UNREAD -> getString(R.string.plan_to_read)
                READING -> getString(R.string.reading)
                COMPLETED -> getString(R.string.completed)
                else -> ""
            }
        }

    override fun completedStatus(): Int = COMPLETED

    override fun readingStatus(): Int = READING

    override fun planningStatus(): Int = UNREAD

    override fun getScoreList(): List<String> = emptyList()

    override fun displayScore(track: Track): String = ""

    override suspend fun add(track: Track): Track {
        track.status = READING
        updateNewTrackInfo(track)
        return pushProgress(track)
    }

    override suspend fun update(
        track: Track,
        setToRead: Boolean,
    ): Track {
        updateTrackStatus(track, setToRead)
        return pushProgress(track)
    }

    override suspend fun bind(track: Track): Track = track

    override suspend fun search(query: String): List<TrackSearch> {
        TODO("Not yet implemented: search")
    }

    override suspend fun refresh(track: Track): Track {
        val remoteTrack = fetchTrackSearch(track.tracking_url)
        track.copyPersonalFrom(remoteTrack)
        track.total_chapters = remoteTrack.total_chapters
        return track
    }

    override suspend fun login(
        username: String,
        password: String,
    ) {
        loginNoop()
    }

    override fun loginNoop() {
        saveCredentials(NOOP_USER, NOOP_PASS)
    }

    override suspend fun match(manga: Manga): TrackSearch? =
        try {
            fetchTrackSearch(manga.url)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    companion object {
        const val UNREAD = 1
        const val READING = 2
        const val COMPLETED = 3

        private const val NOOP_USER = "user"
        private const val NOOP_PASS = "pass"
    }
}
