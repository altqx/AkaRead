package app.akaread.data.backup

import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.akaread.R
import app.akaread.data.notification.Notifications
import app.akaread.di.AppGraph
import app.akaread.util.system.DataSyncTimeoutGuard
import app.akaread.util.system.launcherIconBitmap
import app.akaread.util.system.localeContext
import app.akaread.util.system.notificationBuilder
import app.akaread.util.system.notificationManager
import app.akaread.util.system.tryToSetForeground
import app.akaread.util.system.wasStoppedByDataSyncTimeout
import app.akaread.util.system.withIOContext
import com.hippo.unifile.UniFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.util.concurrent.TimeUnit

class BackupCreatorJob(
    private val context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {
    override suspend fun getForegroundInfo(): ForegroundInfo {
        Notifications.ensureChannelsCreated(context)
        val localizedContext = context.localeContext
        val notification =
            localizedContext
                .notificationBuilder(Notifications.CHANNEL_BACKUP_RESTORE_PROGRESS) {
                    setLargeIcon(localizedContext.launcherIconBitmap())
                    setSmallIcon(R.drawable.ic_akaread_notification)
                    setContentTitle(localizedContext.getString(R.string.creating_backup))
                    setProgress(0, 0, true)
                    setAutoCancel(false)
                    setOngoing(true)
                    setOnlyAlertOnce(true)
                    setCategory(NotificationCompat.CATEGORY_PROGRESS)
                    setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                }.build()
        val id = Notifications.ID_BACKUP_PROGRESS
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

        val appGraph = AppGraph.get()
        val preferences = appGraph.preferencesHelper
        val storageManager = appGraph.storageManager
        val notifier = BackupNotifier(context.localeContext)
        val explicitUri = inputData.getString(LOCATION_URI_KEY)?.let { Uri.parse(it) }
        val flags = inputData.getInt(BACKUP_FLAGS_KEY, BackupConst.BACKUP_ALL)
        val isAutoBackup = inputData.getBoolean(IS_AUTO_BACKUP_KEY, true)
        val unifiedAutoBackupDir =
            if (isAutoBackup && explicitUri == null && storageManager.getBaseDirectory() != null) {
                storageManager.getAutomaticBackupsDirectory()
            } else {
                null
            }
        val uri =
            explicitUri
                ?: unifiedAutoBackupDir?.uri
                ?: preferences.backupsDirectory().get().toUri()

        return try {
            if (isStopped || timeoutGuard.isExceeded()) {
                if (wasStoppedByDataSyncTimeout() || timeoutGuard.isExceeded()) {
                    Timber.w("BackupCreatorJob stopped before backup due to dataSync foreground service timeout")
                    if (!isAutoBackup) notifier.showBackupError(context.getString(R.string.cancelled))
                }
                return Result.success()
            }

            notifier.showBackupProgress()
            val loaded = withTimeoutOrNull(timeoutGuard.remainingMs()) { appGraph.sourceManager.awaitLoaded() }
            if (loaded == null || isStopped || timeoutGuard.isExceeded()) {
                if (loaded == null || wasStoppedByDataSyncTimeout() || timeoutGuard.isExceeded()) {
                    Timber.w("BackupCreatorJob reached dataSync foreground service soft limit; stopping gracefully")
                    if (!isAutoBackup) notifier.showBackupError(context.getString(R.string.cancelled))
                }
                return Result.success()
            }

            val location =
                withIOContext {
                    BackupCreator(context).createBackup(
                        uri = uri,
                        flags = flags,
                        isAutoBackup = isAutoBackup,
                        createAutomaticSubdir = unifiedAutoBackupDir == null,
                    )
                }
            if (!isAutoBackup) {
                UniFile.fromUri(context, location.toUri())?.let(notifier::showBackupComplete)
            }
            Result.success()
        } catch (e: CancellationException) {
            if (wasStoppedByDataSyncTimeout()) {
                Timber.w("BackupCreatorJob stopped due to dataSync foreground service timeout")
                if (!isAutoBackup) notifier.showBackupError(context.getString(R.string.cancelled))
            }
            throw e
        } catch (e: Exception) {
            Timber.e(e)
            if (!isAutoBackup) notifier.showBackupError(e.message)
            Result.failure()
        } finally {
            context.notificationManager.cancel(Notifications.ID_BACKUP_PROGRESS)
        }
    }

    companion object {
        fun isManualJobRunning(context: Context): Boolean {
            val list = WorkManager.getInstance(context).getWorkInfosByTag(TAG_MANUAL).get()
            return list.any { it.state == WorkInfo.State.RUNNING }
        }

        fun setupTask(
            context: Context,
            prefInterval: Int? = null,
        ) {
            val preferences = AppGraph.get().preferencesHelper
            val interval = prefInterval ?: preferences.backupInterval().get()
            val workManager = WorkManager.getInstance(context)
            if (interval > 0) {
                val request =
                    PeriodicWorkRequestBuilder<BackupCreatorJob>(
                        interval.toLong(),
                        TimeUnit.HOURS,
                        10,
                        TimeUnit.MINUTES,
                    ).addTag(TAG_AUTO)
                        .setInputData(workDataOf(IS_AUTO_BACKUP_KEY to true))
                        .build()

                workManager.enqueueUniquePeriodicWork(TAG_AUTO, ExistingPeriodicWorkPolicy.UPDATE, request)
            } else {
                workManager.cancelUniqueWork(TAG_AUTO)
            }
        }

        fun startNow(
            context: Context,
            uri: Uri,
            flags: Int,
        ) {
            val inputData =
                workDataOf(
                    IS_AUTO_BACKUP_KEY to false,
                    LOCATION_URI_KEY to uri.toString(),
                    BACKUP_FLAGS_KEY to flags,
                )
            val request =
                OneTimeWorkRequestBuilder<BackupCreatorJob>()
                    .addTag(TAG_MANUAL)
                    .setInputData(inputData)
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .build()
            WorkManager.getInstance(context).enqueueUniqueWork(TAG_MANUAL, ExistingWorkPolicy.REPLACE, request)
        }
    }
}

private const val TAG_AUTO = "BackupCreator"
private const val TAG_MANUAL = "$TAG_AUTO:manual"

private const val IS_AUTO_BACKUP_KEY = "is_auto_backup"
private const val LOCATION_URI_KEY = "location_uri"
private const val BACKUP_FLAGS_KEY = "backup_flags"
