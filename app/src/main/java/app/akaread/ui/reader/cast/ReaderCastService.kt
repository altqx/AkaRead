package app.akaread.ui.reader.cast

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.akaread.R
import app.akaread.data.notification.Notifications
import app.akaread.di.AppGraph

class ReaderCastService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        val coordinator = AppGraph.get().readerCastCoordinator
        when (intent?.action) {
            ACTION_START -> {
                val subtitle = intent.getStringExtra(EXTRA_SUBTITLE).orEmpty()
                Notifications.ensureChannelsCreated(this)
                val notification = buildNotification(subtitle)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        Notifications.ID_READER_CAST,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                    )
                } else {
                    startForeground(Notifications.ID_READER_CAST, notification)
                }
            }
            ACTION_UPDATE -> {
                val subtitle = intent.getStringExtra(EXTRA_SUBTITLE).orEmpty()
                if (Notifications.hasNotificationPermission(this)) {
                    NotificationManagerCompat.from(this).notify(
                        Notifications.ID_READER_CAST,
                        buildNotification(subtitle),
                    )
                }
            }
            ACTION_PREV_PAGE -> coordinator.dispatchRemoteCommand(CastRemoteCommand.PREV_PAGE)
            ACTION_NEXT_PAGE -> coordinator.dispatchRemoteCommand(CastRemoteCommand.NEXT_PAGE)
            ACTION_STOP -> {
                coordinator.stopAll()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun buildNotification(subtitle: String) =
        NotificationCompat
            .Builder(this, Notifications.CHANNEL_COUCH_EXTRAS)
            .setSmallIcon(R.drawable.ic_akaread_notification)
            .setContentTitle(getString(R.string.couch_cast_notification_title))
            .setContentText(subtitle.ifBlank { getString(R.string.couch_cast_active) })
            .setOngoing(true)
            .setSilent(true)
            .addAction(
                0,
                getString(R.string.couch_cast_prev_page),
                serviceActionIntent(ACTION_PREV_PAGE, 10),
            ).addAction(
                0,
                getString(R.string.couch_cast_next_page),
                serviceActionIntent(ACTION_NEXT_PAGE, 11),
            ).addAction(
                0,
                getString(R.string.couch_cast_stop),
                serviceActionIntent(ACTION_STOP, 12),
            ).build()

    private fun serviceActionIntent(
        action: String,
        requestCode: Int,
    ): PendingIntent =
        PendingIntent.getService(
            this,
            requestCode,
            Intent(this, ReaderCastService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    companion object {
        private const val ACTION_START = "app.akaread.action.CAST_START"
        private const val ACTION_UPDATE = "app.akaread.action.CAST_UPDATE"
        private const val ACTION_PREV_PAGE = "app.akaread.action.CAST_PREV_PAGE"
        private const val ACTION_NEXT_PAGE = "app.akaread.action.CAST_NEXT_PAGE"
        private const val ACTION_STOP = "app.akaread.action.CAST_STOP"
        private const val EXTRA_SUBTITLE = "extra_subtitle"

        fun start(
            context: Context,
            subtitle: String,
        ) {
            val intent =
                Intent(context, ReaderCastService::class.java).apply {
                    action = ACTION_START
                    putExtra(EXTRA_SUBTITLE, subtitle)
                }
            runCatching { context.startForegroundService(intent) }
        }

        fun update(
            context: Context,
            subtitle: String,
        ) {
            val intent =
                Intent(context, ReaderCastService::class.java).apply {
                    action = ACTION_UPDATE
                    putExtra(EXTRA_SUBTITLE, subtitle)
                }
            runCatching { context.startService(intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, ReaderCastService::class.java).setAction(ACTION_STOP)
            runCatching { context.startService(intent) }
        }
    }
}
