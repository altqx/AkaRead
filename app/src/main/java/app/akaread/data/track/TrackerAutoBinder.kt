package app.akaread.data.track

import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Manga
import app.akaread.data.preference.PreferencesHelper
import app.akaread.util.chapter.syncChaptersWithTrackServiceTwoWay
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap

private val mangaBindMutexes = ConcurrentHashMap<Long, Mutex>()

fun selectTrackersToAutoBind(
    sourceTrackers: Map<SManga.Tracker, String>,
    existingSyncIds: Set<Int>,
    loggedInSyncIds: Set<Int>,
): List<Pair<SManga.Tracker, String>> {
    val seenSyncIds = mutableSetOf<Int>()
    val candidates = mutableListOf<Pair<SManga.Tracker, String>>()
    for ((tracker, rawRemoteId) in sourceTrackers) {
        val syncId = trackerIdFor(tracker) ?: continue
        val remoteId = rawRemoteId.trim()
        if (remoteId.isEmpty()) continue
        if (syncId in existingSyncIds || syncId !in loggedInSyncIds) continue
        if (!seenSyncIds.add(syncId)) continue
        candidates.add(tracker to remoteId)
    }
    return candidates
}

suspend fun autoBindSourceTrackers(
    manga: Manga,
    db: DatabaseHelper,
    trackManager: TrackManager,
    preferences: PreferencesHelper,
): Int {
    if (!preferences.autoBindTrackers().get()) return 0
    val mangaId = manga.id ?: return 0
    val sourceTrackers = manga.trackers
    if (sourceTrackers.isEmpty()) return 0

    val mutex = mangaBindMutexes.computeIfAbsent(mangaId) { Mutex() }
    return mutex.withLock {
        val existingSyncIds =
            db
                .getTracks(manga)
                .executeAsBlocking()
                .mapTo(mutableSetOf()) { it.sync_id }
        val loggedInSyncIds =
            trackManager.services
                .filter { it.isLogged && !it.isAuthExpired }
                .mapTo(mutableSetOf()) { it.id }

        val candidates = selectTrackersToAutoBind(sourceTrackers, existingSyncIds, loggedInSyncIds)
        if (candidates.isEmpty()) return@withLock 0

        val twoWaySync = preferences.twowaySyncTracking()
        var boundCount = 0
        for ((tracker, remoteId) in candidates) {
            val service = trackManager.getService(tracker) ?: continue
            if (!service.isLogged || service.isAuthExpired) continue
            try {
                val trackSearch = service.resolveByRemoteId(remoteId) ?: continue
                val track = trackSearch.apply { manga_id = mangaId }
                val binding = service.bind(track)
                binding.manga_id = mangaId
                val result = db.insertTrack(binding).executeAsBlocking()
                binding.id = result.insertedId() ?: binding.id
                if (twoWaySync) {
                    syncChaptersWithTrackServiceTwoWay(
                        db,
                        db.getChapters(manga).executeAsBlocking(),
                        binding,
                        service,
                    )
                }
                boundCount++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Failed to auto-bind %s tracker for %s", tracker.name, manga.title)
            }
        }
        boundCount
    }
}
