package app.akaread.data.track

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.akaread.data.database.models.Track
import app.akaread.di.AppGraph
import app.akaread.util.chapter.delayedTrackingLock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class DelayedTrackingUpdateJob(
    context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {
    override suspend fun doWork(): Result {
        val preferences = AppGraph.get().preferencesHelper
        val db = AppGraph.get().databaseHelper
        val trackManager = AppGraph.get().trackManager
        val cachedTracksByManga = ConcurrentHashMap<Long, CachedTracks>()
        val hasFailures =
            withContext(Dispatchers.IO) {
                processDelayedTrackings(
                    readPending = { synchronized(delayedTrackingLock) { preferences.trackingsToAddOnline().get() } },
                    writePending = { synchronized(delayedTrackingLock) { preferences.trackingsToAddOnline().set(it) } },
                    reconcilePending = { completedOrInvalid ->
                        synchronized(delayedTrackingLock) {
                            preferences.trackingsToAddOnline().set(
                                reconcileDelayedTrackings(preferences.trackingsToAddOnline().get(), completedOrInvalid),
                            )
                        }
                    },
                    processEntry = { entry ->
                        val trackList =
                            (
                                cachedTracksByManga[entry.mangaId]
                                    ?: CachedTracks(
                                        db.getManga(entry.mangaId).executeAsBlocking()?.let { manga ->
                                            db.getTracks(manga).executeAsBlocking()
                                        },
                                    ).also { cachedTracksByManga.putIfAbsent(entry.mangaId, it) }
                            ).tracks ?: return@processDelayedTrackings DelayedTrackingOutcome.INVALID
                        val service = trackManager.getService(entry.trackId)
                        val track = trackList.find { it.sync_id == entry.trackId }
                        if (service == null || track == null) {
                            return@processDelayedTrackings DelayedTrackingOutcome.INVALID
                        }
                        try {
                            track.last_chapter_read = entry.chapterNumber
                            val updated = service.update(track, true)
                            db.insertTrack(updated).executeAsBlocking()
                            DelayedTrackingOutcome.SUCCESS
                        } catch (e: TimeoutCancellationException) {
                            Timber.e(e)
                            DelayedTrackingOutcome.RETRY_TRANSPORT
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: IOException) {
                            Timber.e(e)
                            DelayedTrackingOutcome.RETRY_TRANSPORT
                        } catch (e: Exception) {
                            Timber.e(e)
                            if (e.hasTransportCause()) {
                                DelayedTrackingOutcome.RETRY_TRANSPORT
                            } else {
                                DelayedTrackingOutcome.RETRY
                            }
                        }
                    },
                )
            }
        return if (hasFailures) Result.retry() else Result.success()
    }

    companion object {
        private const val TAG = "DelayedTrackingUpdate"

        fun setupTask(context: Context) {
            val constraints =
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            val request =
                OneTimeWorkRequestBuilder<DelayedTrackingUpdateJob>()
                    .setConstraints(constraints)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 20, TimeUnit.SECONDS)
                    .addTag(TAG)
                    .build()

            WorkManager
                .getInstance(context)
                .enqueueUniqueWork(TAG, ExistingWorkPolicy.REPLACE, request)
        }
    }
}

internal data class DelayedTrackingEntry(
    val raw: String,
    val mangaId: Long,
    val trackId: Int,
    val chapterNumber: Float,
)

internal enum class DelayedTrackingOutcome {
    SUCCESS,
    INVALID,
    RETRY,
    RETRY_TRANSPORT,
}

private class CachedTracks(
    val tracks: List<Track>?,
)

private fun Throwable.hasTransportCause(): Boolean {
    var current: Throwable? = this
    while (current != null) {
        if (current is IOException) return true
        current = current.cause
    }
    return false
}

private const val DEFAULT_PER_TRACKER_CONCURRENCY = 4

internal fun parseDelayedTrackingEntry(raw: String): DelayedTrackingEntry? {
    val items = raw.split(":")
    if (items.size != 3) return null
    val mangaId = items[0].toLongOrNull() ?: return null
    val trackId = items[1].toIntOrNull() ?: return null
    val chapterNumber = items[2].toFloatOrNull() ?: return null
    return DelayedTrackingEntry(raw, mangaId, trackId, chapterNumber)
}

internal fun reconcileDelayedTrackings(
    current: Set<String>,
    completedOrInvalid: Set<String>,
): Set<String> = current - completedOrInvalid

internal suspend fun processDelayedTrackings(
    readPending: () -> Set<String>,
    writePending: (Set<String>) -> Unit,
    processEntry: suspend (DelayedTrackingEntry) -> DelayedTrackingOutcome,
    perTrackerConcurrency: Int = DEFAULT_PER_TRACKER_CONCURRENCY,
    reconcilePending: ((Set<String>) -> Unit)? = null,
): Boolean {
    val snapshot = readPending()
    if (snapshot.isEmpty()) return false

    val completedOrInvalid = ConcurrentHashMap.newKeySet<String>()
    val parsed = mutableListOf<DelayedTrackingEntry>()
    for (raw in snapshot) {
        val entry = parseDelayedTrackingEntry(raw)
        if (entry == null) {
            completedOrInvalid.add(raw)
        } else {
            parsed.add(entry)
        }
    }

    val hasFailures = AtomicBoolean(false)
    val maxConcurrency = perTrackerConcurrency.coerceAtLeast(1)
    try {
        coroutineScope {
            val rootJob = coroutineContext[Job]
            for ((_, trackerEntries) in parsed.groupBy { it.trackId }) {
                launch {
                    val circuitOpen = AtomicBoolean(false)
                    val semaphore = Semaphore(maxConcurrency)
                    try {
                        coroutineScope {
                            val trackerJob = coroutineContext[Job]
                            for ((_, mangaEntries) in trackerEntries.groupBy { it.mangaId }) {
                                launch {
                                    if (circuitOpen.get()) {
                                        hasFailures.set(true)
                                        return@launch
                                    }
                                    semaphore.withPermit {
                                        for (entry in mangaEntries.sortedBy { it.chapterNumber }) {
                                            if (circuitOpen.get()) {
                                                hasFailures.set(true)
                                                break
                                            }
                                            val outcome =
                                                try {
                                                    processEntry(entry)
                                                } catch (e: CancellationException) {
                                                    if (!circuitOpen.get()) {
                                                        rootJob?.cancel(e)
                                                    }
                                                    throw e
                                                }
                                            when (outcome) {
                                                DelayedTrackingOutcome.SUCCESS,
                                                DelayedTrackingOutcome.INVALID,
                                                -> completedOrInvalid.add(entry.raw)
                                                DelayedTrackingOutcome.RETRY -> hasFailures.set(true)
                                                DelayedTrackingOutcome.RETRY_TRANSPORT -> {
                                                    hasFailures.set(true)
                                                    if (circuitOpen.compareAndSet(false, true)) {
                                                        trackerJob?.cancel(CancellationException("Tracker transport circuit open"))
                                                    }
                                                    break
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        if (!circuitOpen.get() || rootJob?.isCancelled == true) {
                            throw e
                        }
                    }
                }
            }
        }
    } finally {
        if (completedOrInvalid.isNotEmpty()) {
            if (reconcilePending != null) {
                reconcilePending(completedOrInvalid)
            } else {
                writePending(reconcileDelayedTrackings(readPending(), completedOrInvalid))
            }
        }
    }
    return hasFailures.get()
}
