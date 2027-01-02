package app.akaread.extension

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.akaread.R
import app.akaread.data.notification.NotificationReceiver
import app.akaread.data.notification.Notifications
import app.akaread.util.system.launcherIconBitmap
import app.akaread.util.system.notificationBuilder
import app.akaread.util.system.notificationManager

class ExtensionInstallNotifier(
    private val context: Context,
) {
    private val notificationBitmap by lazy {
        context.launcherIconBitmap()
    }

    private val cancelIntent by lazy {
        NotificationReceiver.cancelExtensionUpdatePendingBroadcast(context)
    }

    val progressNotificationBuilder by lazy {
        Notifications.ensureChannelsCreated(context)
        context.notificationBuilder(Notifications.CHANNEL_EXT_PROGRESS) {
            setSmallIcon(android.R.drawable.stat_sys_download)
            setLargeIcon(notificationBitmap)
            setContentTitle(context.getString(R.string.updating_extensions))
            setProgress(0, 0, true)
            setOngoing(true)
            setSilent(true)
            setOnlyAlertOnce(true)
            setCategory(NotificationCompat.CATEGORY_PROGRESS)
            setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            color = ContextCompat.getColor(context, R.color.primaryAkaRead)
            addAction(R.drawable.ic_notification_close_24dp, context.getString(android.R.string.cancel), cancelIntent)
        }
    }

    fun showProgressNotification(
        progress: Int,
        max: Int,
    ) {
        context.notificationManager.notify(
            Notifications.ID_EXTENSION_PROGRESS,
            progressNotificationBuilder
                .setChannelId(Notifications.CHANNEL_EXT_PROGRESS)
                .setContentTitle(context.getString(R.string.updating_extensions))
                .setProgress(max, progress, progress == 0)
                .build(),
        )
    }

    fun showUpdatedNotification(
        extensions: List<ExtensionManager.ExtensionInfo>,
        hideContent: Boolean,
    ) {
        val notification =
            context.notificationBuilder(Notifications.CHANNEL_EXT_UPDATED) {
                setLargeIcon(notificationBitmap)
                setContentTitle(
                    context.resources.getQuantityString(
                        R.plurals.extensions_updated_plural,
                        extensions.size,
                        extensions.size,
                    ),
                )
                setSmallIcon(R.drawable.ic_extension_updated_24dp)
                setOngoing(false)
                setSilent(false)
                setAutoCancel(true)
                color = ContextCompat.getColor(context, R.color.primaryAkaRead)
                setContentIntent(NotificationReceiver.openExtensionsPendingActivity(context))
                if (!hideContent) {
                    setContentText(extensions.joinToString(", ") { it.name })
                }
            }.build()
        context.notificationManager.notify(Notifications.ID_UPDATED_EXTS, notification)
    }
}
