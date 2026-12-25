package app.akaread.data.download

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.akaread.R
import app.akaread.data.download.model.Download
import app.akaread.data.library.LibraryUpdateNotifier
import app.akaread.data.notification.LiveUpdateNotificationHelper
import app.akaread.data.notification.NotificationHandler
import app.akaread.data.notification.NotificationReceiver
import app.akaread.data.notification.Notifications
import app.akaread.data.preference.PreferencesHelper
import app.akaread.util.chapter.ChapterUtil.Companion.preferredChapterName
import app.akaread.util.lang.chop
import app.akaread.util.system.launcherIconBitmap
import app.akaread.util.system.localeContext
import app.akaread.util.system.notificationBuilder
import app.akaread.util.system.notificationManager
import app.akaread.di.fromAppGraph
import java.util.regex.Pattern

/**
 * DownloadNotifier is used to show notifications when downloading one or multiple chapters.
 *
 * @param context context of application
 */
internal class DownloadNotifier(
    private val context: Context,
) : DownloadEventSink {
    private val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }

    /**
     * Notification builder.
     */
    private val notification by lazy {
        Notifications.ensureChannelsCreated(context)
        NotificationCompat
            .Builder(context, Notifications.CHANNEL_DOWNLOADER)
            .setLargeIcon(context.launcherIconBitmap())
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
    }

    /**
     * Status of download. Used for correct notification icon.
     */
    private var isDownloading = false

    /**
     * Updated when error is thrown
     */
    var errorThrown = false

    /**
     * Shows a notification from this builder.
     *
     * @param id the id of the notification.
     */
    private fun NotificationCompat.Builder.show(id: Int = Notifications.ID_DOWNLOAD_CHAPTER) {
        Notifications.ensureChannelsCreated(context)
        context.notificationManager.notify(id, build())
    }

    /**
     * Dismiss the downloader's notification. Downloader error notifications use a different id, so
     * those can only be dismissed by the user.
     */
    override fun dismiss() {
        context.notificationManager.cancel(Notifications.ID_DOWNLOAD_CHAPTER)
    }

    override fun onQueueEmpty() {
        dismiss()
    }

    @Synchronized
    fun setPlaceholder(download: Download?): NotificationCompat.Builder {
        val context = context.localeContext
        with(notification) {
            // Check if first call.
            if (!isDownloading) {
                setSmallIcon(android.R.drawable.stat_sys_download)
                setAutoCancel(false)
                clearActions()
                setOngoing(true)
                // Open download manager when clicked
                setContentIntent(NotificationHandler.openDownloadManagerPendingActivity(context))
                color = ContextCompat.getColor(context, R.color.primaryAkaRead)
                isDownloading = true
                // Pause action
                addAction(
                    R.drawable.ic_notification_pause_24dp,
                    context.getString(R.string.pause),
                    NotificationReceiver.pauseDownloadsPendingBroadcast(context),
                )
            }

            if (download != null && !preferences.hideNotificationContent()) {
                val title = download.manga.title.chop(15)
                val quotedTitle = Pattern.quote(title)
                val name = download.chapter.preferredChapterName(context, download.manga, preferences)
                val chapter =
                    name.replaceFirst(
                        "$quotedTitle[\\s]*[-]*[\\s]*"
                            .toRegex(RegexOption.IGNORE_CASE),
                        "",
                    )
                setContentTitle("$title - $chapter".chop(30))
                setContentText(context.getString(R.string.downloading))
            } else {
                setContentTitle(context.getString(R.string.downloading))
                setContentText(null)
            }
            val accentColor = ContextCompat.getColor(context, R.color.primaryAkaRead)
            LiveUpdateNotificationHelper.applyLiveUpdateProgress(
                builder = this,
                enabled = preferences.liveUpdateNotifications().get(),
                current = 0,
                total = 0,
                indeterminate = true,
                accentColor = accentColor,
            )
        }
        return notification
    }

    /**
     * Called when download progress changes.
     *
     * @param download download object containing download information.
     */
    @Synchronized
    override fun onProgressChange(download: Download) {
        val pages = download.pages ?: return
        // Create notification
        with(notification) {
            // Check if first call.
            if (!isDownloading) {
                setSmallIcon(android.R.drawable.stat_sys_download)
                setAutoCancel(false)
                clearActions()
                setOngoing(true)
                // Open download manager when clicked
                color = ContextCompat.getColor(context, R.color.primaryAkaRead)
                setContentIntent(NotificationHandler.openDownloadManagerPendingActivity(context))
                isDownloading = true
                // Pause action
                addAction(
                    R.drawable.ic_notification_pause_24dp,
                    context.getString(R.string.pause),
                    NotificationReceiver.pauseDownloadsPendingBroadcast(context),
                )
            }

            val downloadingProgressText =
                context.localeContext
                    .getString(R.string.downloading_progress)
                    .format(download.downloadedImages, pages.size)

            if (preferences.hideNotificationContent()) {
                setContentTitle(downloadingProgressText)
            } else {
                val title = download.manga.title.chop(15)
                val quotedTitle = Pattern.quote(title)
                val name = download.chapter.preferredChapterName(context, download.manga, preferences)
                val chapter =
                    name.replaceFirst(
                        "$quotedTitle[\\s]*[-]*[\\s]*".toRegex(RegexOption.IGNORE_CASE),
                        "",
                    )
                setContentTitle("$title - $chapter".chop(30))
                setContentText(downloadingProgressText)
            }
            val accentColor = ContextCompat.getColor(context, R.color.primaryAkaRead)
            LiveUpdateNotificationHelper.applyLiveUpdateProgress(
                builder = this,
                enabled = preferences.liveUpdateNotifications().get(),
                current = download.downloadedImages,
                total = pages.size,
                indeterminate = false,
                accentColor = accentColor,
            )
        }
        // Displays the progress bar on notification
        notification.show()
    }

    /**
     * Show notification when download is paused.
     */
    @Synchronized
    override fun onDownloadPaused() {
        val context = context.localeContext
        with(notification) {
            setContentTitle(context.getString(R.string.paused))
            setContentText(context.getString(R.string.download_paused))
            setSmallIcon(R.drawable.ic_notification_pause_24dp)
            setAutoCancel(false)
            setOngoing(false)
            setRequestPromotedOngoing(false)
            setShortCriticalText(null)
            setStyle(null)
            setProgress(0, 0, false)
            color = ContextCompat.getColor(context, R.color.primaryAkaRead)
            clearActions()
            // Open download manager when clicked
            setContentIntent(NotificationHandler.openDownloadManagerPendingActivity(context))
            // Resume action
            addAction(
                R.drawable.ic_notification_play_24dp,
                context.getString(R.string.resume),
                NotificationReceiver.resumeDownloadsPendingBroadcast(context),
            )
            // Clear action
            addAction(
                R.drawable.ic_notification_close_24dp,
                context.getString(R.string.cancel_all),
                NotificationReceiver.clearDownloadsPendingBroadcast(context),
            )
            show()
        }

        // Reset initial values
        isDownloading = false
    }

    /**
     * Called when the downloader receives a warning.
     *
     * @param reason the text to show.
     */
    @Synchronized
    override fun onWarning(reason: String) {
        val context = context.localeContext
        with(notification) {
            setContentTitle(context.getString(R.string.downloads))
            setContentText(reason)
            color = ContextCompat.getColor(context, R.color.primaryAkaRead)
            setSmallIcon(R.drawable.ic_warning_white_24dp)
            setOngoing(false)
            setRequestPromotedOngoing(false)
            setShortCriticalText(null)
            setStyle(null)
            setAutoCancel(true)
            clearActions()
            setContentIntent(NotificationHandler.openDownloadManagerPendingActivity(context))
            setProgress(0, 0, false)
        }
        notification.show(Notifications.ID_DOWNLOAD_CHAPTER_ERROR)

        // Reset download information
        isDownloading = false
    }

    /**
     * Called when the downloader has too many downloads from one source.
     */
    fun massDownloadWarning() {
        val context = context.localeContext
        val notification =
            context
                .notificationBuilder(Notifications.CHANNEL_DOWNLOADER) {
                    setContentTitle(context.getString(R.string.warning))
                    setSmallIcon(R.drawable.ic_warning_white_24dp)
                    setStyle(
                        NotificationCompat
                            .BigTextStyle()
                            .bigText(context.getString(R.string.download_queue_size_warning)),
                    )
                    setContentIntent(
                        NotificationHandler.openUrl(
                            context,
                            LibraryUpdateNotifier.HELP_WARNING_URL,
                        ),
                    )
                    setTimeoutAfter(30000)
                }.build()

        context.notificationManager.notify(
            Notifications.ID_DOWNLOAD_SIZE_WARNING,
            notification,
        )
    }

    /**
     * Called when the downloader receives an error. It's shown as a separate notification to avoid
     * being overwritten.
     *
     * @param error string containing error information.
     * @param chapter string containing chapter title.
     */
    @Synchronized
    override fun onError(
        error: String?,
        chapter: String?,
        mangaTitle: String?,
        customIntent: Intent?,
    ) {
        // Create notification
        val context = context.localeContext
        with(notification) {
            setContentTitle(
                mangaTitle?.plus(": $chapter") ?: context.getString(R.string.download_error),
            )
            setContentText(error ?: context.getString(R.string.could_not_download_unexpected_error))
            setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    error ?: context.getString(R.string.could_not_download_unexpected_error),
                ),
            )
            setSmallIcon(android.R.drawable.stat_sys_warning)
            setCategory(NotificationCompat.CATEGORY_ERROR)
            setOngoing(false)
            setRequestPromotedOngoing(false)
            setShortCriticalText(null)
            clearActions()
            setAutoCancel(true)
            if (customIntent != null) {
                setContentIntent(
                    PendingIntent.getActivity(
                        context,
                        0,
                        customIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
            } else {
                setContentIntent(NotificationHandler.openDownloadManagerPendingActivity(context))
            }
            color = ContextCompat.getColor(context, R.color.primaryAkaRead)
            setProgress(0, 0, false)
        }
        notification.show(Notifications.ID_DOWNLOAD_CHAPTER_ERROR)

        // Reset download information
        errorThrown = true
        isDownloading = false
    }
}
