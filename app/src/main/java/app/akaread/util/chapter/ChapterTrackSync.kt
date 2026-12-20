package app.akaread.util.chapter

import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.Track
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.track.DelayedTrackingUpdateJob
import app.akaread.data.track.TrackService
import app.akaread.data.track.model.AutoTrackState
import app.akaread.di.AppGraph
import app.akaread.util.system.isOnline
import app.akaread.util.system.launchIO
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import timber.log.Timber

internal data class TrackSyncResolution(
    val chaptersToMarkRead: List<Chapter>,
    val remoteLastChapterRead: Float?,
)

internal fun resolveTwoWayTrackSync(
    chapters: List<Chapter>,
    remoteLastChapterRead: Float,
): TrackSyncResolution {
    val recognizedChapters = chapters.filter { it.isRecognizedNumber }.sortedBy { it.chapter_number }
    if (recognizedChapters.isEmpty()) {
        return TrackSyncResolution(emptyList(), null)
    }

    val chaptersToMarkRead =
        recognizedChapters.filter { chapter ->
            chapter.chapter_number <= remoteLastChapterRead &&
                !chapter.read &&
                remoteLastChapterRead >= 2f
        }

    val localLastRead =
        recognizedChapters
            .takeWhile { chapter ->
                chapter.read ||
                    (chapter.chapter_number <= remoteLastChapterRead && remoteLastChapterRead >= 2f)
            }.lastOrNull()
            ?.chapter_number ?: 0f

    val updatedRemote =
        if (localLastRead > 0f && localLastRead > remoteLastChapterRead) {
            localLastRead
        } else {
            null
        }

    return TrackSyncResolution(
        chaptersToMarkRead = chaptersToMarkRead,
        remoteLastChapterRead = updatedRemote,
    )
}

/**
 * Helper method for syncing a remote track with the local chapters, and back
 *
 * @param db the database.
 * @param chapters a list of chapters from the source.
 * @param remoteTrack the remote Track object.
 * @param service the tracker service.
 */
fun syncChaptersWithTrackServiceTwoWay(
    db: DatabaseHelper,
    chapters: List<Chapter>,
    remoteTrack: Track,
    service: TrackService,
) {
    val resolution = resolveTwoWayTrackSync(chapters, remoteTrack.last_chapter_read)
    if (resolution.chaptersToMarkRead.isNotEmpty()) {
        resolution.chaptersToMarkRead.forEach { it.read = true }
        db.updateChaptersProgress(resolution.chaptersToMarkRead).executeAsBlocking()
    }

    val updatedRemoteLastRead = resolution.remoteLastChapterRead ?: return
    remoteTrack.last_chapter_read = updatedRemoteLastRead

    launchIO {
        try {
            service.update(remoteTrack)
            db.insertTrack(remoteTrack).executeAsBlocking()
        } catch (e: Throwable) {
            Timber.w(e)
        }
    }
}

private var trackingJobs = HashMap<Long, Pair<Job?, Float?>>()

/**
 * Starts the service that updates the last chapter read in sync services. This operation
 * will run in a background thread and errors are ignored.
 */
fun updateTrackChapterMarkedAsRead(
    db: DatabaseHelper,
    preferences: PreferencesHelper,
    newLastChapter: Chapter?,
    mangaId: Long?,
    delay: Long = 3000,
    force: Boolean = false,
    fetchTracks: (suspend () -> Unit)? = null,
) {
    if (!force && preferences.autoUpdateTrackOnMarkRead().get() != AutoTrackState.ALWAYS) return
    mangaId ?: return

    val newChapterRead = newLastChapter?.chapter_number ?: 0f

    // To avoid unnecessary calls if multiple marked as read for same manga
    if (trackingJobs[mangaId]?.second ?: 0f < newChapterRead) {
        trackingJobs[mangaId]?.first?.cancel()

        // We want these to execute even if the presenter is destroyed
        trackingJobs[mangaId] = launchIO {
            delay(delay)
            updateTrackChapterRead(db, preferences, mangaId, newChapterRead)
            fetchTracks?.invoke()
            trackingJobs.remove(mangaId)
        } to newChapterRead
    }
}

suspend fun updateTrackChapterRead(
    db: DatabaseHelper,
    preferences: PreferencesHelper,
    mangaId: Long?,
    newChapterRead: Float,
    retryWhenOnline: Boolean = false,
): List<Pair<TrackService, String?>> {
    val trackManager = AppGraph.get().trackManager
    val trackList = db.getTracks(mangaId).executeAsBlocking()
    val failures = mutableListOf<Pair<TrackService, String?>>()
    trackList.map { track ->
        val service = trackManager.getService(track.sync_id)
        if (service != null && service.isLogged && newChapterRead > track.last_chapter_read) {
            if (retryWhenOnline && !preferences.context.isOnline()) {
                delayTrackingUpdate(preferences, mangaId, newChapterRead, track)
            } else if (preferences.context.isOnline()) {
                try {
                    track.last_chapter_read = newChapterRead
                    service.update(track, true)
                    db.insertTrack(track).executeAsBlocking()
                } catch (e: Exception) {
                    Timber.e(e)
                    failures.add(service to e.localizedMessage)
                    if (retryWhenOnline) {
                        delayTrackingUpdate(preferences, mangaId, newChapterRead, track)
                    }
                }
            }
        }
    }
    return failures
}

private fun delayTrackingUpdate(
    preferences: PreferencesHelper,
    mangaId: Long?,
    newChapterRead: Float,
    track: Track,
) {
    val trackings = preferences.trackingsToAddOnline().get().toMutableSet()
    val currentTracking = trackings.find { it.startsWith("$mangaId:${track.sync_id}:") }
    trackings.remove(currentTracking)
    trackings.add("$mangaId:${track.sync_id}:$newChapterRead")
    preferences.trackingsToAddOnline().set(trackings)
    DelayedTrackingUpdateJob.setupTask(preferences.context)
}
