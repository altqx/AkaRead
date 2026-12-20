package app.akaread.ui.reader

import android.app.PendingIntent
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import coil3.asDrawable
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import app.akaread.R
import app.akaread.data.notification.NotificationHandler
import app.akaread.data.notification.NotificationReceiver
import app.akaread.data.notification.Notifications
import app.akaread.util.system.notificationManager
import java.io.File

class SaveImageNotifier(
    private val context: Context,
) {
    private val notificationBuilder = NotificationCompat.Builder(context, Notifications.CHANNEL_COMMON)

    private val notificationId: Int
        get() = Notifications.ID_DOWNLOAD_IMAGE

    fun onComplete(file: File) {
        enqueueNotification(data = file, file = file, uri = null)
    }

    fun onComplete(uri: Uri) {
        enqueueNotification(data = uri, file = null, uri = uri)
    }

    private fun enqueueNotification(
        data: Any,
        file: File?,
        uri: Uri?,
    ) {
        val request =
            ImageRequest
                .Builder(context)
                .memoryCachePolicy(CachePolicy.DISABLED)
                .diskCachePolicy(CachePolicy.DISABLED)
                // Notification BigPictureStyle / largeIcon requires a software bitmap on Android 9+.
                .allowHardware(false)
                .data(data)
                .size(720, 1280)
                .target(
                    onSuccess = {
                        val bitmap = (it.asDrawable(context.resources) as? BitmapDrawable)?.bitmap
                        if (bitmap != null) {
                            showCompleteNotification(file, uri, bitmap)
                        } else {
                            onError(null)
                        }
                    },
                    onError = {
                        onError(null)
                    },
                ).build()
        context.imageLoader.enqueue(request)
    }

    private fun showCompleteNotification(
        file: File?,
        uri: Uri?,
        image: Bitmap,
    ) {
        with(notificationBuilder) {
            setContentTitle(context.getString(R.string.picture_saved))
            setSmallIcon(R.drawable.ic_photo_24dp)
            setStyle(NotificationCompat.BigPictureStyle().bigPicture(image))
            setLargeIcon(image)
            setAutoCancel(true)
            color = ContextCompat.getColor(context, R.color.primaryAkaRead)
            clearActions()

            if (file != null) {
                setContentIntent(NotificationHandler.openImagePendingActivity(context, file))
                addAction(
                    R.drawable.ic_notification_share_24dp,
                    context.getString(R.string.share),
                    NotificationReceiver.shareImagePendingBroadcast(context, file.absolutePath, notificationId),
                )
                addAction(
                    R.drawable.ic_notification_delete_24dp,
                    context.getString(R.string.delete),
                    NotificationReceiver.deleteImagePendingBroadcast(context, file.absolutePath, notificationId),
                )
            } else if (uri != null) {
                setContentIntent(openImagePendingIntent(uri))
                addAction(
                    R.drawable.ic_notification_share_24dp,
                    context.getString(R.string.share),
                    shareImagePendingIntent(uri),
                )
            }

            updateNotification()
        }
    }

    private fun openImagePendingIntent(uri: Uri): PendingIntent {
        val intent =
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "image/*")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
            }
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun shareImagePendingIntent(uri: Uri): PendingIntent {
        val shareIntent =
            Intent(Intent.ACTION_SEND).apply {
                putExtra(Intent.EXTRA_STREAM, uri)
                flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_CLEAR_TOP
                clipData = ClipData.newRawUri(null, uri)
                type = "image/*"
            }
        return PendingIntent.getActivity(
            context,
            0,
            shareIntent,
            PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun onClear() {
        context.notificationManager.cancel(notificationId)
    }

    private fun updateNotification() {
        context.notificationManager.notify(notificationId, notificationBuilder.build())
    }

    fun onError(error: String?) {
        with(notificationBuilder) {
            setContentTitle(context.getString(R.string.download_error))
            setContentText(error ?: context.getString(R.string.unknown_error))
            setSmallIcon(android.R.drawable.ic_menu_report_image)
        }
        updateNotification()
    }
}
