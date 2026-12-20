package eu.kanade.tachiyomi.data.track.kitsu

import android.content.Context
import android.graphics.Color
import androidx.annotation.StringRes
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.data.track.TrackService
import eu.kanade.tachiyomi.data.track.extractTrackSearchId
import eu.kanade.tachiyomi.data.track.model.TrackSearch
import eu.kanade.tachiyomi.data.track.updateNewTrackInfo
import eu.kanade.tachiyomi.network.HttpException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import timber.log.Timber
import uy.kohesive.injekt.injectLazy
import java.text.DecimalFormat

class Kitsu(
    private val context: Context,
    id: Int,
) : TrackService(id) {
    private data class RatingSystem(
        val name: String,
        val scoreList: List<String>,
        val twentyScale: List<Int>,
    )

    companion object {
        const val READING = 1
        const val COMPLETED = 2
        const val ON_HOLD = 3
        const val DROPPED = 4
        const val PLAN_TO_READ = 5

        const val DEFAULT_STATUS = READING
        const val DEFAULT_SCORE = 0f

        const val RATING_SIMPLE = "simple"
        const val RATING_REGULAR = "regular"
        const val RATING_ADVANCED = "advanced"

        internal val RATING_SYSTEMS = listOf(RATING_SIMPLE, RATING_REGULAR, RATING_ADVANCED)

        private val ratingSystems =
            mapOf(
                RATING_SIMPLE to
                    RatingSystem(
                        name = RATING_SIMPLE,
                        scoreList = listOf("-", "😡", "😐", "😊", "😀"),
                        twentyScale = (2..20 step 6).toList(),
                    ),
                RATING_REGULAR to
                    RatingSystem(
                        name = RATING_REGULAR,
                        scoreList =
                            DecimalFormat("0.#").let { df ->
                                (0..10).map { "${df.format(it / 2.0)} ★" }
                            },
                        twentyScale = (2..20 step 2).toList(),
                    ),
                RATING_ADVANCED to
                    RatingSystem(
                        name = RATING_ADVANCED,
                        scoreList =
                            DecimalFormat("0.#").let { df ->
                                listOf("0") + (2..20).map { df.format(it / 2.0) }
                            },
                        twentyScale = (2..20).toList(),
                    ),
            )

        private fun ratingSystemFor(scoreType: String): RatingSystem {
            val normalized = scoreType.lowercase()
            return ratingSystems[normalized] ?: throw IllegalArgumentException("Unknown score type $normalized")
        }

        internal fun normalizeScoreType(ratingSystem: String?): String {
            val normalized = ratingSystem?.lowercase() ?: return RATING_ADVANCED
            return if (normalized in RATING_SYSTEMS) normalized else RATING_ADVANCED
        }

        internal fun getScoreList(scoreType: String): List<String> = ratingSystemFor(scoreType).scoreList

        internal fun indexToScore(
            index: Int,
            scoreType: String,
        ): Float {
            if (index == 0) return 0f
            return ratingSystemFor(scoreType).twentyScale[index - 1] / 2f
        }

        internal fun displayScore(
            score: Float,
            scoreType: String,
        ): String {
            val ratingSystem = ratingSystemFor(scoreType)
            val ratingTwenty = score * 2.0
            return ratingSystem.scoreList[ratingSystem.twentyScale.indexOfLast { it <= ratingTwenty } + 1]
        }

        internal fun get10PointScore(score: Float): Float = score
    }

    @StringRes
    override fun nameRes() = R.string.kitsu

    override val supportsReadingDates: Boolean = true

    override val supportsPrivateTracking: Boolean = true

    private val json: Json by injectLazy()

    private val interceptor by lazy { KitsuInterceptor(this) }

    private val api by lazy { KitsuApi(client, interceptor) }

    private val scorePreference by lazy { trackPreferences.kitsuScoreType() }

    override fun getLogo() = R.drawable.ic_tracker_kitsu

    override fun getTrackerColor() = Color.rgb(253, 117, 92)

    override fun getLogoColor() = Color.rgb(51, 37, 50)

    override fun getStatusList(): List<Int> = listOf(READING, PLAN_TO_READ, COMPLETED, ON_HOLD, DROPPED)

    override fun isCompletedStatus(index: Int) = getStatusList()[index] == COMPLETED

    override fun completedStatus(): Int = COMPLETED

    override fun readingStatus() = READING

    override fun planningStatus() = PLAN_TO_READ

    override fun getStatus(status: Int): String =
        with(context) {
            when (status) {
                READING -> getString(R.string.currently_reading)
                PLAN_TO_READ -> getString(R.string.want_to_read)
                COMPLETED -> getString(R.string.completed)
                ON_HOLD -> getString(R.string.on_hold)
                DROPPED -> getString(R.string.dropped)
                else -> ""
            }
        }

    override fun getGlobalStatus(status: Int): String =
        with(context) {
            when (status) {
                READING -> getString(R.string.reading)
                PLAN_TO_READ -> getString(R.string.plan_to_read)
                COMPLETED -> getString(R.string.completed)
                ON_HOLD -> getString(R.string.on_hold)
                DROPPED -> getString(R.string.dropped)
                else -> ""
            }
        }

    override fun getScoreList(): List<String> = getScoreList(scorePreference.get())

    override fun get10PointScore(score: Float): Float = Companion.get10PointScore(score)

    override fun indexToScore(index: Int): Float = indexToScore(index, scorePreference.get())

    override fun displayScore(track: Track): String = displayScore(track.score, scorePreference.get())

    override suspend fun update(
        track: Track,
        setToRead: Boolean,
    ): Track {
        updateTrackStatus(track, setToRead, setToComplete = true, mustReadToComplete = false)
        return api.updateLibManga(track)
    }

    override suspend fun add(track: Track): Track {
        track.score = DEFAULT_SCORE
        track.status = DEFAULT_STATUS
        updateNewTrackInfo(track)
        return api.addLibManga(track, getUserId())
    }

    override suspend fun bind(track: Track): Track {
        val remoteTrack = api.findLibManga(track, getUserId())
        return if (remoteTrack != null) {
            track.copyPersonalFrom(remoteTrack)
            track.media_id = remoteTrack.media_id
            update(track)
        } else {
            add(track)
        }
    }

    override fun canRemoveFromService() = true

    override suspend fun removeFromService(track: Track): Boolean = api.remove(track)

    override suspend fun search(query: String): List<TrackSearch> {
        query.extractTrackSearchId()?.let { id ->
            if (id.isEmpty()) return emptyList()
            return api.getMangaDetails(id)?.let { listOf(it) } ?: emptyList()
        }

        return api.search(query)
    }

    override suspend fun refresh(track: Track): Track {
        val remoteTrack = api.getLibManga(track)
        track.copyPersonalFrom(remoteTrack)
        track.total_chapters = remoteTrack.total_chapters
        return track
    }

    override suspend fun login(
        username: String,
        password: String,
    ) {
        val oauth = api.login(username, password)
        interceptor.newAuth(oauth)
        val (userId, ratingSystem, displayName) = api.getCurrentUserProfile()
        val normalized = normalizeScoreType(ratingSystem)
        if (normalized != ratingSystem?.lowercase()) {
            Timber.e("Unsupported Kitsu score type: $ratingSystem")
        }
        scorePreference.set(normalized)
        saveCredentials(username, userId)
        saveDisplayUsername(displayName.ifBlank { username })
    }

    override suspend fun refreshUser() {
        if (!isLogged) return
        try {
            val (_, ratingSystem, displayName) = api.getCurrentUserProfile()
            scorePreference.set(normalizeScoreType(ratingSystem))
            if (displayName.isNotBlank()) {
                saveDisplayUsername(displayName)
            }
            clearAuthExpired()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e is HttpException && e.code == 401) {
                markAuthExpired()
            }
            Timber.w(e, "Failed to refresh Kitsu user")
        }
    }

    override fun logout() {
        super.logout()
        interceptor.newAuth(null)
    }

    private fun getUserId(): String = getPassword()

    fun saveToken(oauth: OAuth?) {
        trackPreferences.trackToken(this).set(json.encodeToString(oauth))
    }

    fun restoreToken(): OAuth? =
        try {
            json.decodeFromString<OAuth>(trackPreferences.trackToken(this).get())
        } catch (e: Exception) {
            null
        }
}
