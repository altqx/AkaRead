package app.akaread.data.download

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.akaread.data.preference.PreferencesHelper
import app.akaread.di.AppGraph
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

class ScheduledDownloadWorker(
    context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {
    private val downloadManager: DownloadManager = AppGraph.get().downloadManager
    private val preferences: PreferencesHelper = AppGraph.get().preferencesHelper

    override suspend fun doWork(): Result {
        downloadManager.awaitRestored()
        if (!downloadManager.hasQueue()) {
            return Result.success()
        }
        if (!preferences.downloadScheduleEnabled().get()) {
            DownloadJob.start(applicationContext, respectSchedule = false)
            return Result.success()
        }
        val state =
            DownloadScheduleCalculator.evaluate(
                now = ZonedDateTime.now(),
                startMinutes = preferences.downloadScheduleStartMinutes().get(),
                endMinutes = preferences.downloadScheduleEndMinutes().get(),
            )
        if (state.isInsideWindow) {
            DownloadJob.start(applicationContext, respectSchedule = true)
        } else {
            scheduleNextWindow(applicationContext, preferences, state.delayUntilStartMs)
        }
        return Result.success()
    }

    companion object {
        const val UNIQUE_WORK_NAME = "ScheduledDownloader"

        fun scheduleNextWindow(
            context: Context,
            preferences: PreferencesHelper,
            delayMs: Long? = null,
        ) {
            val computedDelayMs =
                delayMs ?: DownloadScheduleCalculator
                    .evaluate(
                        now = ZonedDateTime.now(),
                        startMinutes = preferences.downloadScheduleStartMinutes().get(),
                        endMinutes = preferences.downloadScheduleEndMinutes().get(),
                    ).delayUntilStartMs

            val requireUnmetered =
                preferences.downloadScheduleRequireUnmetered().get() ||
                    preferences.downloadOnlyOverWifi()
            val constraints =
                Constraints
                    .Builder()
                    .setRequiredNetworkType(
                        if (requireUnmetered) NetworkType.UNMETERED else NetworkType.CONNECTED,
                    ).setRequiresCharging(preferences.downloadScheduleRequireCharging().get())
                    .setRequiresBatteryNotLow(preferences.downloadScheduleRequireBatteryNotLow().get())
                    .build()

            val request =
                OneTimeWorkRequestBuilder<ScheduledDownloadWorker>()
                    .addTag(UNIQUE_WORK_NAME)
                    .setInitialDelay(computedDelayMs.coerceAtLeast(0L), TimeUnit.MILLISECONDS)
                    .setConstraints(constraints)
                    .build()

            WorkManager
                .getInstance(context)
                .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}
