package app.akaread.data.backup

import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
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
import app.akaread.util.system.DataSyncTimeoutGuard
import app.akaread.util.system.jobIsRunning
import app.akaread.util.system.localeContext
import app.akaread.util.system.notificationManager
import app.akaread.util.system.tryToSetForeground
import app.akaread.util.system.wasStoppedByDataSyncTimeout
import app.akaread.util.system.withIOContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

class BackupRestoreJob(
    val context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {
    private val notifier = BackupNotifier(context.localeContext)
    private val restorer = BackupRestorer(context, notifier)

    override suspend fun getForegroundInfo(): ForegroundInfo {
        Notifications.ensureChannelsCreated(context)
        val notification = notifier.showRestoreProgress(progress = -1).build()
        val id = Notifications.ID_RESTORE_PROGRESS
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(id, notification)
        }
    }

    override suspend fun doWork(): Result {
        Notifications.ensureChannelsCreated(context)
        val timeoutGuard = DataSyncTimeoutGuard()
        tryToSetForeground()

        return try {
            val uriPath = inputData.getString(BackupConst.EXTRA_URI) ?: return Result.failure()
            val flags = inputData.getInt(BACKUP_FLAGS_KEY, BackupConst.RESTORE_ALL)
            val uri = Uri.parse(uriPath) ?: return Result.failure()

            if (isStopped || timeoutGuard.isExceeded()) {
                if (wasStoppedByDataSyncTimeout() || timeoutGuard.isExceeded()) {
                    Timber.w("BackupRestoreJob stopped before restore due to dataSync foreground service timeout")
                    notifier.showRestoreError(context.getString(R.string.restoring_backup_canceled))
                }
                return Result.success()
            }

            val completed =
                withTimeoutOrNull(timeoutGuard.remainingMs()) {
                    withIOContext {
                        restorer.restoreBackup(uri, flags)
                    }
                }
            when {
                completed == null || timeoutGuard.isExceeded() -> {
                    Timber.w("BackupRestoreJob reached dataSync foreground service soft limit; stopping gracefully")
                    notifier.showRestoreError(context.getString(R.string.restoring_backup_canceled))
                    Result.success()
                }
                !completed -> {
                    notifier.showRestoreError(context.getString(R.string.restoring_backup_canceled))
                    Result.failure()
                }
                else -> Result.success()
            }
        } catch (exception: CancellationException) {
            if (wasStoppedByDataSyncTimeout()) {
                Timber.w("BackupRestoreJob stopped due to dataSync foreground service timeout")
            }
            notifier.showRestoreError(context.getString(R.string.restoring_backup_canceled))
            throw exception
        } catch (exception: Exception) {
            Timber.e(exception)
            val logFile = restorer.writeErrorLog(exception.message).takeIf { it.isFile }
            notifier.showRestoreError(exception.message, logFile)
            Result.failure()
        } finally {
            context.notificationManager.cancel(Notifications.ID_RESTORE_PROGRESS)
        }
    }

    companion object {
        private const val TAG = "BackupRestorer"

        fun start(
            context: Context,
            uri: Uri,
            flags: Int = BackupConst.RESTORE_ALL,
        ) {
            val request =
                OneTimeWorkRequestBuilder<BackupRestoreJob>()
                    .addTag(TAG)
                    .setInputData(
                        workDataOf(
                            BackupConst.EXTRA_URI to uri.toString(),
                            BACKUP_FLAGS_KEY to flags,
                        ),
                    ).setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .build()
            WorkManager
                .getInstance(context)
                .enqueueUniqueWork(TAG, ExistingWorkPolicy.REPLACE, request)
        }

        fun stop(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(TAG)
        }

        fun isRunning(context: Context) = WorkManager.getInstance(context).jobIsRunning(TAG)
    }
}

private const val BACKUP_FLAGS_KEY = "restore_flags" // Int
