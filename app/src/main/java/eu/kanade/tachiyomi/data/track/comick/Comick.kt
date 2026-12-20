package eu.kanade.tachiyomi.data.track.comick

import android.content.Context
import android.graphics.Color
import androidx.annotation.StringRes
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.data.track.TrackService
import eu.kanade.tachiyomi.data.track.comick.dto.ComickOAuth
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

class Comick(
    private val context: Context,
    id: Int,
) : TrackService(id) {
    private val json: Json by injectLazy()

    private val interceptor by lazy { ComickInterceptor(this, json) }
    private val api by lazy { ComickApi(id, client, interceptor, json) }

    @StringRes
    override fun nameRes() = R.string.comick

    override fun getLogo() = R.drawable.ic_tracker_comick

    override fun getTrackerColor() = Color.rgb(122, 146, 224)

    override fun getLogoColor() = Color.rgb(248, 247, 255)

    override fun getStatusList(): List<Int> = STATUS_LIST

    override fun isCompletedStatus(index: Int) = getStatusList()[index] == COMPLETED

    override fun completedStatus(): Int = COMPLETED

    override fun readingStatus(): Int = READING

    override fun planningStatus(): Int = PLAN_TO_READ

    override fun getStatus(status: Int): String =
        with(context) {
            when (status) {
                READING -> getString(R.string.reading)
                COMPLETED -> getString(R.string.completed)
                ON_HOLD -> getString(R.string.on_hold)
                DROPPED -> getString(R.string.dropped)
                PLAN_TO_READ -> getString(R.string.plan_to_read)
                else -> ""
            }
        }

    override fun getGlobalStatus(status: Int): String = getStatus(status)

    override fun getScoreList(): List<String> = SCORE_LIST

    override fun displayScore(track: Track): String = displayScore(track.score)

    override suspend fun add(track: Track): Track {
        track.status = DEFAULT_STATUS
        track.score = DEFAULT_SCORE.toFloat()
        updateNewTrackInfo(track)
        return api.addLibManga(track)
    }

    override suspend fun update(
        track: Track,
        setToRead: Boolean,
    ): Track {
        updateTrackStatus(track, setToRead, setToComplete = true, mustReadToComplete = false)
        if (track.status == READING && track.last_chapter_read == 1f && track.started_reading_date == 0L) {
            track.started_reading_date = System.currentTimeMillis()
        }
        return api.updateLibManga(track)
    }

    override suspend fun bind(track: Track): Track {
        val remoteTrack = api.findLibManga(track)
        return if (remoteTrack != null) {
            track.copyPersonalFrom(remoteTrack)
            track.title = remoteTrack.title
            update(track)
        } else {
            add(track)
        }
    }

    override fun canRemoveFromService(): Boolean = true

    override suspend fun removeFromService(track: Track): Boolean =
        try {
            api.deleteLibManga(track)
            true
        } catch (e: Exception) {
            Timber.w(e)
            false
        }

    override suspend fun search(query: String): List<TrackSearch> {
        query.extractTrackSearchId()?.let { rawId ->
            val hid = parseComickHid(rawId) ?: return emptyList()
            return api.getMangaDetails(hid)?.let { listOf(it) } ?: emptyList()
        }
        return api.search(query)
    }

    override suspend fun refresh(track: Track): Track {
        val remoteTrack = api.findLibManga(track) ?: throw Exception("Could not find manga")
        track.copyPersonalFrom(remoteTrack)
        return track
    }

    override suspend fun login(
        username: String,
        password: String,
    ) = login(password)

    suspend fun login(code: String) {
        try {
            val oauth = api.getAccessToken(code)
            interceptor.setAuth(oauth)
            val currentUser = api.getCurrentUser()
            saveCredentials("user", oauth.accessToken)
            saveDisplayUsername(currentUser.username ?: currentUser.id)
        } catch (e: Exception) {
            logout()
            if (e is ComickMissingScopesException) throw e
        }
    }

    override suspend fun refreshUser() {
        if (!isLogged) return
        try {
            val currentUser = api.getCurrentUser()
            saveDisplayUsername(currentUser.username ?: currentUser.id)
            clearAuthExpired()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e is HttpException && e.code == 401) {
                markAuthExpired()
            }
            Timber.w(e, "Failed to refresh Comick user")
        }
    }

    fun saveToken(oauth: ComickOAuth?) {
        trackPreferences.trackToken(this).set(json.encodeToString(oauth))
    }

    fun restoreToken(): ComickOAuth? =
        try {
            json.decodeFromString<ComickOAuth>(trackPreferences.trackToken(this).get())
        } catch (_: Exception) {
            null
        }

    fun verifyOAuthState(state: String): Boolean = api.verifyOAuthState(state)

    override fun logout() {
        super.logout()
        trackPreferences.trackToken(this).delete()
        interceptor.setAuth(null)
    }

    companion object {
        const val READING = 1
        const val COMPLETED = 2
        const val ON_HOLD = 3
        const val DROPPED = 4
        const val PLAN_TO_READ = 5

        const val DEFAULT_STATUS = PLAN_TO_READ
        const val DEFAULT_SCORE = 0

        internal val STATUS_LIST = listOf(READING, COMPLETED, ON_HOLD, DROPPED, PLAN_TO_READ)
        internal val SCORE_LIST = IntRange(0, 10).map(Int::toString)

        internal fun displayScore(score: Float): String = score.toInt().toString()
    }
}
