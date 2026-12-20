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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.concurrent.TimeUnit

class DelayedTrackingUpdateJob(
    context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {
    override suspend fun doWork(): Result {
        val preferences = AppGraph.get().preferencesHelper
        val db = AppGraph.get().databaseHelper
        val trackManager = AppGraph.get().trackManager
        val cachedTracksByManga = mutableMapOf<Long, List<Track>?>()
        val hasFailures =
            withContext(Dispatchers.IO) {
                processDelayedTrackings(
                    readPending = { preferences.trackingsToAddOnline().get() },
                    writePending = { preferences.trackingsToAddOnline().set(it) },
                    processEntry = { entry ->
                        val trackList =
                            if (entry.mangaId in cachedTracksByManga) {
                                cachedTracksByManga[entry.mangaId]
                            } else {
                                db.getManga(entry.mangaId).executeAsBlocking()?.let { manga ->
                                    db.getTracks(manga).executeAsBlocking()
                                }.also { cachedTracksByManga[entry.mangaId] = it }
                            } ?: return@processDelayedTrackings DelayedTrackingOutcome.INVALID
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
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Timber.e(e)
                            DelayedTrackingOutcome.RETRY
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
}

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
): Boolean {
    val snapshot = readPending()
    if (snapshot.isEmpty()) return false

    val completedOrInvalid = mutableSetOf<String>()
    val parsed = mutableListOf<DelayedTrackingEntry>()
    for (raw in snapshot) {
        val entry = parseDelayedTrackingEntry(raw)
        if (entry == null) {
            completedOrInvalid.add(raw)
        } else {
            parsed.add(entry)
        }
    }

    var hasFailures = false
    try {
        for ((_, entries) in parsed.groupBy { it.mangaId }) {
            for (entry in entries.sortedBy { it.chapterNumber }) {
                when (processEntry(entry)) {
                    DelayedTrackingOutcome.SUCCESS,
                    DelayedTrackingOutcome.INVALID,
                    -> completedOrInvalid.add(entry.raw)
                    DelayedTrackingOutcome.RETRY -> hasFailures = true
                }
            }
        }
    } finally {
        if (completedOrInvalid.isNotEmpty()) {
            writePending(reconcileDelayedTrackings(readPending(), completedOrInvalid))
        }
    }
    return hasFailures
}
