package app.akaread.data.track

import androidx.annotation.CallSuper
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Track
import app.akaread.data.track.model.TrackSearch
import eu.kanade.tachiyomi.network.NetworkHelper
import app.akaread.util.system.executeOnIO
import app.akaread.di.fromAppGraph
import okhttp3.OkHttpClient

abstract class TrackService(
    val id: Int,
) {
    val trackPreferences: TrackPreferences by fromAppGraph { it.trackPreferences }
    val networkService: NetworkHelper by fromAppGraph { it.networkHelper }
    val db: DatabaseHelper by fromAppGraph { it.databaseHelper }

    open fun canRemoveFromService() = false

    open val client: OkHttpClient
        get() = networkService.client

    // Name of the manga sync service to display
    @StringRes
    abstract fun nameRes(): Int

    // Application and remote support for reading dates
    open val supportsReadingDates: Boolean = false

    // Whether the remote service supports marking a tracked entry as private
    open val supportsPrivateTracking: Boolean = false

    @DrawableRes
    abstract fun getLogo(): Int

    abstract fun getTrackerColor(): Int

    abstract fun getLogoColor(): Int

    abstract fun getStatusList(): List<Int>

    abstract fun isCompletedStatus(index: Int): Boolean

    abstract fun completedStatus(): Int

    abstract fun readingStatus(): Int

    abstract fun planningStatus(): Int

    abstract fun getStatus(status: Int): String

    abstract fun getGlobalStatus(status: Int): String

    abstract fun getScoreList(): List<String>

    open fun indexToScore(index: Int): Float = index.toFloat()

    open fun get10PointScore(score: Float): Float = score

    abstract fun displayScore(track: Track): String

    abstract suspend fun add(track: Track): Track

    abstract suspend fun update(
        track: Track,
        setToRead: Boolean = false,
    ): Track

    abstract suspend fun bind(track: Track): Track

    abstract suspend fun search(query: String): List<TrackSearch>

    open suspend fun resolveByRemoteId(remoteId: String): TrackSearch? {
        if (this is EnhancedTrackService) return null
        val trimmed = remoteId.trim()
        if (trimmed.isEmpty()) return null
        return search("$SEARCH_ID_PREFIX$trimmed").firstOrNull()
    }

    abstract suspend fun refresh(track: Track): Track

    abstract suspend fun login(
        username: String,
        password: String,
    )

    open suspend fun removeFromService(track: Track): Boolean = false

    open fun updateTrackStatus(
        track: Track,
        setToReadStatus: Boolean,
        setToComplete: Boolean = false,
        mustReadToComplete: Boolean = false,
    ) {
        if (setToReadStatus && track.status == planningStatus() && track.last_chapter_read != 0f) {
            track.status = readingStatus()
        }
        if (setToComplete &&
            (!mustReadToComplete || track.status == readingStatus()) &&
            track.total_chapters != 0 &&
            track.last_chapter_read.toInt() == track.total_chapters
        ) {
            track.status = completedStatus()
        }
    }

    @CallSuper
    open fun logout() {
        trackPreferences.setCredentials(this, "", "")
    }

    open val isLogged: Boolean
        get() =
            getUsername().isNotEmpty() &&
                getPassword().isNotEmpty()

    open val isAuthExpired: Boolean
        get() = isLogged && trackPreferences.trackAuthExpired(this).get()

    open suspend fun refreshUser() = Unit

    fun getUsername() = trackPreferences.trackUsername(this).get()

    fun getDisplayUsername(): String = trackPreferences.trackDisplayUsername(this).get().ifBlank { getUsername() }

    fun saveDisplayUsername(displayName: String) {
        trackPreferences.trackDisplayUsername(this).set(displayName)
    }

    internal fun markAuthExpired() {
        if (isLogged) {
            trackPreferences.trackAuthExpired(this).set(true)
        }
    }

    internal fun clearAuthExpired() {
        trackPreferences.trackAuthExpired(this).set(false)
    }

    fun getPassword() = trackPreferences.trackPassword(this).get()

    fun saveCredentials(
        username: String,
        password: String,
    ) {
        trackPreferences.setCredentials(this, username, password)
    }
}

suspend fun TrackService.updateNewTrackInfo(track: Track) {
    val manga = db.getManga(track.manga_id).executeOnIO()
    val allRead =
        manga?.isOneShotOrCompleted(db) == true &&
            db.getChapters(track.manga_id).executeOnIO().let { chapters ->
                chapters.isNotEmpty() && chapters.all { it.read }
            }
    if (supportsReadingDates) {
        track.started_reading_date = getStartDate(track)
        track.finished_reading_date = getCompletedDate(track, allRead)
    }
    track.last_chapter_read = getLastChapterRead(track).takeUnless {
        it == 0f && allRead
    } ?: 1f
    if (track.last_chapter_read == 0f) {
        track.status = planningStatus()
    }
    if (allRead) {
        track.status = completedStatus()
    }
}

suspend fun TrackService.getStartDate(track: Track): Long {
    if (db.getChapters(track.manga_id).executeOnIO().any { it.read }) {
        val chapters = db.getHistoryByMangaId(track.manga_id).executeOnIO().filter { it.last_read > 0 }
        val date = chapters.minOfOrNull { it.last_read } ?: return 0L
        return if (date <= 0L) 0L else date
    }
    return 0L
}

suspend fun TrackService.getCompletedDate(
    track: Track,
    allRead: Boolean,
): Long {
    if (allRead) {
        val chapters = db.getHistoryByMangaId(track.manga_id).executeOnIO()
        val date = chapters.maxOfOrNull { it.last_read } ?: return 0L
        return if (date <= 0L) 0L else date
    }
    return 0L
}

suspend fun TrackService.getLastChapterRead(track: Track): Float {
    val chapters = db.getChapters(track.manga_id).executeOnIO()
    val lastChapterRead = chapters.filter { it.read }.minByOrNull { it.source_order }
    return lastChapterRead?.takeIf { it.isRecognizedNumber }?.chapter_number ?: 0f
}

internal const val SEARCH_ID_PREFIX = "id:"

internal fun String.extractTrackSearchId(): String? =
    if (startsWith(SEARCH_ID_PREFIX)) {
        substringAfter(SEARCH_ID_PREFIX).trim()
    } else {
        null
    }

internal fun parseTrackIntId(rawId: String): Int? = rawId.trim().toIntOrNull()?.takeIf { it > 0 }

internal fun parseMangaUpdatesId(rawId: String): Long? {
    val trimmed = rawId.trim()
    if (trimmed.isEmpty()) return null
    val decimal = trimmed.toLongOrNull()
    if (decimal != null) return decimal.takeIf { it > 0L }
    if (!trimmed.all { it in '0'..'9' || it in 'a'..'z' || it in 'A'..'Z' }) return null
    return try {
        trimmed.toLong(36).takeIf { it > 0L }
    } catch (_: NumberFormatException) {
        null
    }
}
