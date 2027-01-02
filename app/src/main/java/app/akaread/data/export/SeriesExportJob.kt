package app.akaread.data.export

import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.akaread.R
import app.akaread.data.notification.Notifications
import app.akaread.di.AppGraph
import app.akaread.util.system.DataSyncTimeoutGuard
import app.akaread.util.system.notificationBuilder
import app.akaread.util.system.notificationManager
import app.akaread.util.system.tryToSetForeground
import kotlinx.coroutines.CancellationException
import timber.log.Timber

class SeriesExportJob(
    context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {
    private val seriesExporter: SeriesExporter = AppGraph.get().seriesExporter

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val notification =
            applicationContext
                .notificationBuilder(Notifications.CHANNEL_BACKUP_RESTORE_PROGRESS) {
                    setContentTitle(applicationContext.getString(R.string.storage_export_in_progress))
                    setSmallIcon(R.drawable.ic_akaread_notification)
                    setOngoing(true)
                    setProgress(0, 0, true)
                }.build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    override suspend fun doWork(): Result {
        val mangaId = inputData.getLong(KEY_MANGA_ID, -1L)
        if (mangaId <= 0L) return Result.failure()
        val formatName = inputData.getString(KEY_FORMAT) ?: SeriesExportFormat.FLAT_CBZ.name
        val format = runCatching { SeriesExportFormat.valueOf(formatName) }.getOrDefault(SeriesExportFormat.FLAT_CBZ)
        val preset = EreaderExportPreset.fromId(inputData.getString(KEY_PRESET))
        val rtl = inputData.getBoolean(KEY_RTL, true)
        val targetUri = inputData.getString(KEY_TARGET_URI)?.takeIf { it.isNotBlank() }?.toUri()
        val timeoutGuard = DataSyncTimeoutGuard()

        tryToSetForeground()
        return try {
            val result =
                seriesExporter.exportSeries(
                    request =
                        SeriesExportRequest(
                            mangaId = mangaId,
                            format = format,
                            preset = preset,
                            rightToLeft = rtl,
                            targetUri = targetUri,
                        ),
                    onProgress = { done, total ->
                        if (timeoutGuard.isExceeded()) {
                            throw IllegalStateException("Export exceeded dataSync foreground limit")
                        }
                        val progressNotif =
                            applicationContext
                                .notificationBuilder(Notifications.CHANNEL_BACKUP_RESTORE_PROGRESS) {
                                    setContentTitle(applicationContext.getString(R.string.storage_export_in_progress))
                                    setContentText("$done / $total")
                                    setSmallIcon(R.drawable.ic_akaread_notification)
                                    setOngoing(true)
                                    setProgress(total, done, false)
                                }.build()
                        applicationContext.notificationManager.notify(NOTIFICATION_ID, progressNotif)
                    },
                )

            val doneNotif =
                applicationContext
                    .notificationBuilder(Notifications.CHANNEL_BACKUP_RESTORE_COMPLETE) {
                        setContentTitle(applicationContext.getString(R.string.storage_export_complete))
                        setContentText(result.outputDisplayPath)
                        setStyle(NotificationCompat.BigTextStyle().bigText(result.outputDisplayPath))
                        setSmallIcon(R.drawable.ic_akaread_notification)
                        setAutoCancel(true)
                    }.build()
            applicationContext.notificationManager.notify(NOTIFICATION_COMPLETE_ID, doneNotif)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Timber.e(e, "Series export failed")
            val failNotif =
                applicationContext
                    .notificationBuilder(Notifications.CHANNEL_BACKUP_RESTORE_COMPLETE) {
                        setContentTitle(applicationContext.getString(R.string.storage_export_failed))
                        setContentText(e.message.orEmpty())
                        setSmallIcon(R.drawable.ic_akaread_notification)
                        setAutoCancel(true)
                    }.build()
            applicationContext.notificationManager.notify(NOTIFICATION_COMPLETE_ID, failNotif)
            Result.failure()
        } finally {
            applicationContext.notificationManager.cancel(NOTIFICATION_ID)
        }
    }

    companion object {
        private const val UNIQUE_NAME = "SeriesExportJob"
        private const val NOTIFICATION_ID = 5021
        private const val NOTIFICATION_COMPLETE_ID = 5022
        private const val KEY_MANGA_ID = "manga_id"
        private const val KEY_FORMAT = "format"
        private const val KEY_PRESET = "preset"
        private const val KEY_RTL = "rtl"
        private const val KEY_TARGET_URI = "target_uri"

        fun enqueue(
            context: Context,
            mangaId: Long,
            format: SeriesExportFormat,
            preset: EreaderExportPreset = EreaderExportPreset.ORIGINAL,
            rightToLeft: Boolean = true,
            targetUri: Uri? = null,
        ) {
            val request =
                OneTimeWorkRequestBuilder<SeriesExportJob>()
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .setInputData(
                        workDataOf(
                            KEY_MANGA_ID to mangaId,
                            KEY_FORMAT to format.name,
                            KEY_PRESET to preset.id,
                            KEY_RTL to rightToLeft,
                            KEY_TARGET_URI to targetUri?.toString().orEmpty(),
                        ),
                    ).build()
            WorkManager
                .getInstance(context)
                .enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}
