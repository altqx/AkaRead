package app.akaread.data.backup

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.hippo.unifile.UniFile
import app.akaread.R
import app.akaread.data.notification.LiveUpdateNotificationHelper
import app.akaread.data.notification.NotificationReceiver
import app.akaread.data.notification.Notifications
import app.akaread.data.preference.PreferencesHelper
import app.akaread.util.storage.getUriCompat
import app.akaread.util.system.launcherIconBitmap
import app.akaread.util.system.notificationBuilder
import app.akaread.util.system.notificationManager
import app.akaread.di.fromAppGraph
import java.io.File
import java.util.concurrent.TimeUnit

class BackupNotifier(
    private val context: Context,
) {
    private val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }

    private val progressNotificationBuilder =
        context.notificationBuilder(Notifications.CHANNEL_BACKUP_RESTORE_PROGRESS) {
            setLargeIcon(context.launcherIconBitmap())
            setSmallIcon(R.drawable.ic_akaread_notification)
            setAutoCancel(false)
            setOngoing(true)
            setCategory(NotificationCompat.CATEGORY_PROGRESS)
            setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        }

    private val completeNotificationBuilder =
        context.notificationBuilder(Notifications.CHANNEL_BACKUP_RESTORE_COMPLETE) {
            setLargeIcon(context.launcherIconBitmap())
            setSmallIcon(R.drawable.ic_akaread_notification)
            setAutoCancel(true)
        }

    private fun NotificationCompat.Builder.show(id: Int) {
        Notifications.ensureChannelsCreated(context)
        context.notificationManager.notify(id, build())
    }

    fun showBackupProgress() {
        val accentColor = ContextCompat.getColor(context, R.color.primaryAkaRead)
        val builder =
            with(progressNotificationBuilder) {
                setContentTitle(context.getString(R.string.creating_backup))
                LiveUpdateNotificationHelper.applyLiveUpdateProgress(
                    builder = this,
                    enabled = preferences.liveUpdateNotifications().get(),
                    current = 0,
                    total = 0,
                    indeterminate = true,
                    accentColor = accentColor,
                )
                setOnlyAlertOnce(true)
            }

        builder.show(Notifications.ID_BACKUP_PROGRESS)
    }

    fun showBackupError(error: String?) {
        context.notificationManager.cancel(Notifications.ID_BACKUP_PROGRESS)

        with(completeNotificationBuilder) {
            setContentTitle(context.getString(R.string.backup_failed))
            setContentText(error)
            clearActions()

            show(Notifications.ID_BACKUP_COMPLETE)
        }
    }

    fun showBackupComplete(unifile: UniFile) {
        context.notificationManager.cancel(Notifications.ID_BACKUP_PROGRESS)

        with(completeNotificationBuilder) {
            setContentTitle(context.getString(R.string.backup_created))
            setContentText(unifile.filePath ?: unifile.name)

            // Clear old actions if they exist
            clearActions()

            addAction(
                R.drawable.ic_notification_share_24dp,
                context.getString(R.string.share),
                NotificationReceiver.shareBackupPendingActivity(context, unifile.uri, Notifications.ID_BACKUP_COMPLETE),
            )

            show(Notifications.ID_BACKUP_COMPLETE)
        }
    }

    fun showRestoreProgress(
        content: String = "",
        progress: Int = 0,
        maxAmount: Int = 100,
    ): NotificationCompat.Builder {
        val builder =
            with(progressNotificationBuilder) {
                setContentTitle(context.getString(R.string.restoring_backup))

                if (!preferences.hideNotificationContent()) {
                    setContentText(content)
                }

                val accentColor = ContextCompat.getColor(context, R.color.primaryAkaRead)
                LiveUpdateNotificationHelper.applyLiveUpdateProgress(
                    builder = this,
                    enabled = preferences.liveUpdateNotifications().get(),
                    current = progress.coerceAtLeast(0),
                    total = maxAmount,
                    indeterminate = progress == -1,
                    accentColor = accentColor,
                )
                setOnlyAlertOnce(true)

                // Clear old actions if they exist
                clearActions()

                addAction(
                    R.drawable.ic_notification_close_24dp,
                    context.getString(R.string.stop),
                    NotificationReceiver.cancelRestorePendingBroadcast(context, Notifications.ID_RESTORE_PROGRESS),
                )
            }

        if (progress != -1) {
            builder.show(Notifications.ID_RESTORE_PROGRESS)
        }

        return builder
    }

    fun showRestoreError(
        error: String?,
        logFile: File? = null,
    ) {
        context.notificationManager.cancel(Notifications.ID_RESTORE_PROGRESS)

        with(completeNotificationBuilder) {
            setContentTitle(context.getString(R.string.restore_error))
            setContentText(error)
            clearActions()

            if (logFile != null && logFile.isFile) {
                val uri = logFile.getUriCompat(context)
                addAction(
                    R.drawable.ic_eye_24dp,
                    context.getString(R.string.open_log),
                    NotificationReceiver.openErrorOrSkippedLogPendingActivity(context, uri),
                )
            }

            show(Notifications.ID_RESTORE_COMPLETE)
        }
    }

    fun showRestoreComplete(
        time: Long,
        errorCount: Int,
        path: String?,
        file: String?,
    ) {
        context.notificationManager.cancel(Notifications.ID_RESTORE_PROGRESS)

        val timeString =
            context.getString(
                R.string.restore_duration,
                TimeUnit.MILLISECONDS.toMinutes(time),
                TimeUnit.MILLISECONDS.toSeconds(time) -
                    TimeUnit.MINUTES.toSeconds(
                        TimeUnit.MILLISECONDS.toMinutes(time),
                    ),
            )

        with(completeNotificationBuilder) {
            setContentTitle(context.getString(R.string.restore_completed))
            setContentText(context.resources.getQuantityString(R.plurals.restore_completed_message, errorCount, timeString, errorCount))

            // Clear old actions if they exist
            clearActions()

            if (errorCount > 0 && !path.isNullOrEmpty() && !file.isNullOrEmpty()) {
                val destFile = File(path, file)
                val uri = destFile.getUriCompat(context)

                addAction(
                    R.drawable.ic_eye_24dp,
                    context.getString(R.string.open_log),
                    NotificationReceiver.openErrorOrSkippedLogPendingActivity(context, uri),
                )
            }

            show(Notifications.ID_RESTORE_COMPLETE)
        }
    }
}
