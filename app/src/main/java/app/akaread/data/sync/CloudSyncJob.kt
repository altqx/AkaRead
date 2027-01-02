package app.akaread.data.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.akaread.util.system.jobIsRunning
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.concurrent.TimeUnit

class CloudSyncJob(
    context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {
    override suspend fun doWork(): Result =
        try {
            val report =
                withContext(Dispatchers.IO) {
                    CloudSyncCoordinator.fromAppGraph(applicationContext).syncAllConfigured(applicationContext)
                }
            if (report.hasErrors) {
                Timber.w(
                    "CloudSyncJob completed with errors: succeeded=%d conflicts=%d failed=%d skipped=%d",
                    report.succeededCount,
                    report.conflictCount,
                    report.failedCount,
                    report.skippedCount,
                )
                if (report.failedCount > 0 && report.succeededCount == 0 && runAttemptCount < MAX_RETRY_ATTEMPTS) {
                    Result.retry()
                } else if (report.failedCount > 0 && report.succeededCount == 0) {
                    Result.failure()
                } else {
                    Result.success()
                }
            } else {
                Timber.i(
                    "CloudSyncJob completed: succeeded=%d skipped=%d",
                    report.succeededCount,
                    report.skippedCount,
                )
                Result.success()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "CloudSyncJob failed unexpectedly")
            if (runAttemptCount < MAX_RETRY_ATTEMPTS) Result.retry() else Result.failure()
        }

    companion object {
        private const val TAG_AUTO = "CloudSync"
        private const val TAG_MANUAL = "$TAG_AUTO:manual"
        private const val DEFAULT_INTERVAL_HOURS = 6L
        private const val MAX_RETRY_ATTEMPTS = 3

        fun isRunning(context: Context): Boolean {
            val workManager = WorkManager.getInstance(context)
            return workManager.jobIsRunning(TAG_MANUAL) || workManager.jobIsRunning(TAG_AUTO)
        }

        fun setupTask(
            context: Context,
            intervalHours: Long = DEFAULT_INTERVAL_HOURS,
        ) {
            val workManager = WorkManager.getInstance(context)
            if (intervalHours > 0L) {
                val constraints =
                    Constraints
                        .Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                val request =
                    PeriodicWorkRequestBuilder<CloudSyncJob>(
                        intervalHours,
                        TimeUnit.HOURS,
                        15,
                        TimeUnit.MINUTES,
                    ).addTag(TAG_AUTO)
                        .setConstraints(constraints)
                        .build()
                workManager.enqueueUniquePeriodicWork(TAG_AUTO, ExistingPeriodicWorkPolicy.UPDATE, request)
            } else {
                workManager.cancelUniqueWork(TAG_AUTO)
            }
        }

        fun startNow(context: Context) {
            val constraints =
                Constraints
                    .Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            val request =
                OneTimeWorkRequestBuilder<CloudSyncJob>()
                    .addTag(TAG_MANUAL)
                    .setConstraints(constraints)
                    .build()
            WorkManager.getInstance(context).enqueueUniqueWork(TAG_MANUAL, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
