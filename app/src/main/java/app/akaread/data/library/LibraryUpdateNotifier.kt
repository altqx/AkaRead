package app.akaread.data.library

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import coil3.asDrawable
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.transformations
import coil3.transform.CircleCropTransformation
import app.akaread.R
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.LibraryManga
import app.akaread.data.database.models.Manga
import app.akaread.data.download.Downloader
import app.akaread.data.notification.LiveUpdateNotificationHelper
import app.akaread.data.notification.NotificationHandler
import app.akaread.data.notification.NotificationReceiver
import app.akaread.data.notification.Notifications
import app.akaread.data.preference.PreferencesHelper
import app.akaread.ui.main.MainActivity
import app.akaread.util.chapter.ChapterUtil.Companion.preferredChapterName
import app.akaread.util.lang.chop
import app.akaread.util.system.launcherIconBitmap
import app.akaread.util.system.notification
import app.akaread.util.system.notificationBuilder
import app.akaread.util.system.notificationManager
import app.akaread.di.fromAppGraph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.ArrayList

class LibraryUpdateNotifier(
    private val context: Context,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }

    /**
     * Pending intent of action that cancels the library update
     */
    private val cancelIntent by lazy {
        NotificationReceiver.cancelLibraryUpdatePendingBroadcast(context)
    }

    /**
     * Bitmap of the app for notifications.
     */
    private val notificationBitmap by lazy {
        context.launcherIconBitmap()
    }

    private var lastProgressNotificationTime: Long? = null

    fun buildProgressNotification(
        title: String = context.getString(R.string.updating_library),
        contentText: String? = null,
        max: Int = 0,
        progress: Int = 0,
        indeterminate: Boolean = true,
    ): Notification {
        Notifications.ensureChannelsCreated(context)
        val accentColor = ContextCompat.getColor(context, R.color.primaryAkaRead)
        return context
            .notificationBuilder(Notifications.CHANNEL_LIBRARY_PROGRESS) {
                setContentTitle(title)
                setContentText(contentText)
                setSmallIcon(R.drawable.ic_notification_refresh_24dp)
                setLargeIcon(notificationBitmap)
                setOngoing(true)
                setOnlyAlertOnce(true)
                setCategory(NotificationCompat.CATEGORY_PROGRESS)
                setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                setContentIntent(getLibraryIntent())
                color = accentColor
                LiveUpdateNotificationHelper.applyLiveUpdateProgress(
                    builder = this,
                    enabled = preferences.liveUpdateNotifications().get(),
                    current = progress,
                    total = max,
                    indeterminate = indeterminate,
                    accentColor = accentColor,
                    displayCount = if (!indeterminate && max > 0) (progress + 1).coerceAtMost(max) else progress,
                )
                addAction(
                    R.drawable.ic_notification_close_24dp,
                    context.getString(android.R.string.cancel),
                    cancelIntent,
                )
            }.build()
    }

    @Synchronized
    fun showInitialProgressNotification() {
        Notifications.ensureChannelsCreated(context)
        context.notificationManager.notify(
            Notifications.ID_LIBRARY_PROGRESS,
            buildProgressNotification(),
        )
    }

    /**
     * Shows the notification containing the currently updating manga and the progress.
     *
     * @param manga the manga that's being updated.
     * @param current the current progress.
     * @param total the total progress.
     */
    @Synchronized
    fun showProgressNotification(
        manga: Manga,
        current: Int,
        total: Int,
    ) {
        val now = SystemClock.elapsedRealtime()
        if (!shouldEmitProgressNotification(current, total, now, lastProgressNotificationTime)) {
            return
        }
        lastProgressNotificationTime = now

        Notifications.ensureChannelsCreated(context)
        context.notificationManager.notify(
            Notifications.ID_LIBRARY_PROGRESS,
            buildProgressNotification(
                title = "${context.getString(R.string.updating_library)} (${current + 1}/$total)",
                contentText = if (preferences.hideNotificationContent()) null else manga.title,
                max = total,
                progress = current,
                indeterminate = false,
            ),
        )
    }

    /**
     * Shows notification containing update entries that failed with action to open full log.
     *
     * @param errors List of entry titles that failed to update.
     * @param uri Uri for error log file containing all titles that failed.
     */
    fun showUpdateErrorNotification(
        errors: List<String>,
        uri: Uri,
    ) {
        if (errors.isEmpty()) {
            return
        }
        Notifications.ensureChannelsCreated(context)
        val pendingIntent = NotificationReceiver.openErrorOrSkippedLogPendingActivity(context, uri)
        context.notificationManager.notify(
            Notifications.ID_LIBRARY_ERROR,
            context
                .notificationBuilder(Notifications.CHANNEL_LIBRARY_ERROR) {
                    setContentTitle(context.getString(R.string.notification_update_error, errors.size))
                    setContentText(context.getString(R.string.tap_to_see_details))
                    setStyle(
                        NotificationCompat.BigTextStyle().bigText(
                            errors.joinToString("\n") {
                                it.chop(TITLE_MAX_LEN)
                            },
                        ),
                    )
                    setContentIntent(pendingIntent)
                    setSmallIcon(R.drawable.ic_akaread_notification)
                    addAction(
                        R.drawable.ic_file_open_24dp,
                        context.getString(R.string.open_log),
                        pendingIntent,
                    )
                }.build(),
        )
    }

    /**
     * Shows notification containing update entries that were skipped with actions to open full log and learn more.
     *
     * @param skips List of entry titles that were skipped.
     * @param uri Uri for error log file containing all titles that were skipped.
     */
    fun showUpdateSkippedNotification(
        skips: List<String>,
        uri: Uri,
    ) {
        if (skips.isEmpty()) {
            return
        }

        Notifications.ensureChannelsCreated(context)
        context.notificationManager.notify(
            Notifications.ID_LIBRARY_SKIPPED,
            context
                .notificationBuilder(Notifications.CHANNEL_LIBRARY_SKIPPED) {
                    setContentTitle(context.getString(R.string.notification_update_skipped, skips.size))
                    setContentText(context.getString(R.string.tap_to_learn_more))
                    setStyle(
                        NotificationCompat.BigTextStyle().bigText(
                            skips.joinToString("\n") {
                                it.chop(TITLE_MAX_LEN)
                            },
                        ),
                    )
                    setContentIntent(NotificationHandler.openUrl(context, HELP_SKIPPED_URL))
                    setSmallIcon(R.drawable.ic_akaread_notification)
                    addAction(
                        R.drawable.ic_file_open_24dp,
                        context.getString(R.string.open_log),
                        NotificationReceiver.openErrorOrSkippedLogPendingActivity(context, uri),
                    )
                    addAction(
                        R.drawable.ic_notification_help_24dp,
                        context.getString(R.string.learn_why),
                        NotificationHandler.openUrl(context, HELP_SKIPPED_URL),
                    )
                }.build(),
        )
    }

    private class PendingIconNotification(
        val manga: LibraryManga,
        val chapters: Array<Chapter>,
        val chapterNames: List<String>,
        val notificationId: Int,
    )

    /**
     * Shows the notification containing the result of the update done by the service.
     *
     * @param newUpdates a list of manga with new updates.
     */
    fun showResultNotification(newUpdates: Map<LibraryManga, Array<Chapter>>): Job {
        val updates = newUpdates.toMap()
        return scope.launch {
            val notifications = ArrayList<Pair<Notification, Int>>()
            val pendingNetworkIcons = ArrayList<PendingIconNotification>()
            if (!preferences.hideNotificationContent()) {
                updates.forEach {
                    val manga = it.key
                    val chapters = it.value
                    val notificationId = manga.id.hashCode()
                    val chapterNames =
                        chapters.map { chapter ->
                            chapter.preferredChapterName(context, manga, preferences)
                        }

                    // A details refresh running alongside this chapter update may still be
                    // writing a new cover to disk, so the cache-only lookup can miss it.
                    val cachedIcon = getMangaIconBitmap(manga, allowNetwork = false)
                    notifications.add(
                        Pair(
                            buildNewChaptersNotification(manga, chapters, chapterNames, cachedIcon),
                            notificationId,
                        ),
                    )

                    if (cachedIcon == null) {
                        pendingNetworkIcons.add(
                            PendingIconNotification(manga, chapters, chapterNames, notificationId),
                        )
                    }
                }
            }

            Notifications.ensureChannelsCreated(context)
            val notificationManager = NotificationManagerCompat.from(context)
            if (!Notifications.hasNotificationPermission(context)) {
                return@launch
            }
            notificationManager.notify(
                Notifications.ID_NEW_CHAPTERS,
                context.notification(Notifications.CHANNEL_NEW_CHAPTERS) {
                    setSmallIcon(R.drawable.ic_akaread_notification)
                    setLargeIcon(notificationBitmap)
                    setContentTitle(context.getString(R.string.new_chapters_found))
                    color = ContextCompat.getColor(context, R.color.primaryAkaRead)
                    if (updates.size > 1) {
                        setContentText(
                            context.resources.getQuantityString(
                                R.plurals.for_n_titles,
                                updates.size,
                                updates.size,
                            ),
                        )
                        if (!preferences.hideNotificationContent()) {
                            setStyle(
                                NotificationCompat
                                    .BigTextStyle()
                                    .bigText(
                                        updates.keys.joinToString("\n") {
                                            it.title.chop(45)
                                        },
                                    ),
                            )
                        }
                    } else if (!preferences.hideNotificationContent()) {
                        setContentText(
                            updates.keys
                                .first()
                                .title
                                .chop(45),
                        )
                    }
                    priority = NotificationCompat.PRIORITY_HIGH
                    setGroup(Notifications.GROUP_NEW_CHAPTERS)
                    setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
                    setGroupSummary(true)
                    setContentIntent(getNotificationIntent())
                    setAutoCancel(true)
                },
            )

            notifications.forEach {
                notificationManager.notify(it.second, it.first)
            }

            pendingNetworkIcons.forEach { pending ->
                launch {
                    val networkIcon = getMangaIconBitmap(pending.manga, allowNetwork = true) ?: return@launch
                    if (!Notifications.hasNotificationPermission(context)) {
                        return@launch
                    }
                    Notifications.ensureChannelsCreated(context)
                    NotificationManagerCompat.from(context).notify(
                        pending.notificationId,
                        buildNewChaptersNotification(
                            pending.manga,
                            pending.chapters,
                            pending.chapterNames,
                            networkIcon,
                        ),
                    )
                }
            }
        }
    }

    fun showStatusAlertNotifications(alerts: Map<LibraryManga, List<LibraryStatusAlert>>): Job {
        val snapshot = alerts.filterValues { it.isNotEmpty() }
        return scope.launch {
            if (snapshot.isEmpty() || !preferences.notifyHiatusReturnAndFinale().get()) {
                return@launch
            }
            Notifications.ensureChannelsCreated(context)
            if (
                !Notifications.hasNotificationPermission(context) ||
                !Notifications.isNotificationChannelEnabled(context, Notifications.CHANNEL_LIBRARY_STATUS)
            ) {
                return@launch
            }

            val notifications = ArrayList<Pair<Notification, Int>>()
            val hideContent = preferences.hideNotificationContent()
            if (!hideContent) {
                snapshot.forEach { (manga, mangaAlerts) ->
                    val notificationId = statusAlertNotificationId(manga)
                    val icon = getMangaIconBitmap(manga, allowNetwork = false)
                    notifications.add(
                        buildStatusAlertNotification(manga, mangaAlerts, icon) to notificationId,
                    )
                }
            }

            NotificationManagerCompat.from(context).apply {
                notify(
                    Notifications.ID_LIBRARY_STATUS,
                    context.notification(Notifications.CHANNEL_LIBRARY_STATUS) {
                        setSmallIcon(R.drawable.ic_akaread_notification)
                        setLargeIcon(notificationBitmap)
                        setContentTitle(context.getString(R.string.notification_library_status_summary_title))
                        color = ContextCompat.getColor(context, R.color.primaryAkaRead)
                        if (snapshot.size > 1) {
                            setContentText(
                                context.resources.getQuantityString(
                                    R.plurals.for_n_titles,
                                    snapshot.size,
                                    snapshot.size,
                                ),
                            )
                            if (!hideContent) {
                                setStyle(
                                    NotificationCompat
                                        .BigTextStyle()
                                        .bigText(
                                            snapshot.entries.joinToString("\n") { (manga, mangaAlerts) ->
                                                "${manga.title.chop(TITLE_MAX_LEN)} — ${formatStatusAlerts(mangaAlerts)}"
                                            },
                                        ),
                                )
                            }
                        } else if (!hideContent) {
                            val (manga, mangaAlerts) = snapshot.entries.first()
                            setContentText("${manga.title.chop(TITLE_MAX_LEN)} — ${formatStatusAlerts(mangaAlerts)}")
                        }
                        priority = NotificationCompat.PRIORITY_DEFAULT
                        setGroup(Notifications.GROUP_LIBRARY_STATUS)
                        setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
                        setGroupSummary(true)
                        setContentIntent(getNotificationIntent())
                        setAutoCancel(true)
                    },
                )

                notifications.forEach { (notification, id) ->
                    notify(id, notification)
                }
            }
        }
    }

    private fun buildStatusAlertNotification(
        manga: LibraryManga,
        alerts: List<LibraryStatusAlert>,
        icon: Bitmap?,
    ): Notification {
        val message = formatStatusAlerts(alerts)
        return context.notification(Notifications.CHANNEL_LIBRARY_STATUS) {
            setSmallIcon(R.drawable.ic_akaread_notification)
            icon?.let { setLargeIcon(it) }
            setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
            setContentTitle(manga.title)
            color = ContextCompat.getColor(context, R.color.primaryAkaRead)
            setContentText(message)
            setStyle(NotificationCompat.BigTextStyle().bigText(message))
            priority = NotificationCompat.PRIORITY_DEFAULT
            setGroup(Notifications.GROUP_LIBRARY_STATUS)
            setContentIntent(
                NotificationReceiver.openChapterPendingActivity(
                    context,
                    manga,
                    Notifications.ID_LIBRARY_STATUS,
                ),
            )
            setAutoCancel(true)
        }
    }

    private fun formatStatusAlerts(alerts: List<LibraryStatusAlert>): String =
        alerts.joinToString(" • ") { alert ->
            when (alert) {
                is LibraryStatusAlert.HiatusReturn -> {
                    val chaptersLabel =
                        context.resources.getQuantityString(
                            R.plurals.notification_new_chapters_count,
                            alert.newChaptersCount,
                            alert.newChaptersCount,
                        )
                    val returnLabel =
                        if (alert.wasOnHiatus || alert.dormantDays == null) {
                            context.getString(R.string.notification_hiatus_return)
                        } else {
                            context.getString(R.string.notification_dormancy_return, alert.dormantDays)
                        }
                    "$returnLabel ($chaptersLabel)"
                }
                is LibraryStatusAlert.SeriesCompleted ->
                    context.getString(R.string.notification_series_completed)
                is LibraryStatusAlert.SeriesCancelled ->
                    context.getString(R.string.notification_series_cancelled)
            }
        }

    private fun statusAlertNotificationId(manga: LibraryManga): Int {
        val raw = (manga.id ?: manga.url.hashCode().toLong()).hashCode() xor STATUS_ALERT_ID_MASK
        return if (raw == Notifications.ID_LIBRARY_STATUS) raw xor 1 else raw
    }

    /**
     * Fetches the large icon bitmap for a manga's notification. Tries disk cache first;
     * pass [allowNetwork] to fall back to a network fetch when the cache misses.
     */
    private suspend fun getMangaIconBitmap(
        manga: Manga,
        allowNetwork: Boolean,
    ): Bitmap? =
        try {
            val request =
                ImageRequest
                    .Builder(context)
                    .data(manga)
                    .networkCachePolicy(if (allowNetwork) CachePolicy.ENABLED else CachePolicy.DISABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .transformations(CircleCropTransformation())
                    .size(width = ICON_SIZE, height = ICON_SIZE)
                    .build()
            (
                context.imageLoader
                    .execute(request)
                    .image
                    ?.asDrawable(context.resources) as? BitmapDrawable
            )?.bitmap
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }

    private fun buildNewChaptersNotification(
        manga: LibraryManga,
        chapters: Array<Chapter>,
        chapterNames: List<String>,
        icon: Bitmap?,
    ): Notification =
        context.notification(Notifications.CHANNEL_NEW_CHAPTERS) {
            setSmallIcon(R.drawable.ic_akaread_notification)
            icon?.let { setLargeIcon(it) }
            setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
            setContentTitle(manga.title)
            color = ContextCompat.getColor(context, R.color.primaryAkaRead)
            val chaptersNames =
                if (chapterNames.size > MAX_CHAPTERS) {
                    "${chapterNames.take(MAX_CHAPTERS - 1).joinToString(", ")}, " +
                        context.resources.getQuantityString(
                            R.plurals.notification_and_n_more,
                            (chapterNames.size - (MAX_CHAPTERS - 1)),
                            (chapterNames.size - (MAX_CHAPTERS - 1)),
                        )
                } else {
                    chapterNames.joinToString(", ")
                }
            setContentText(chaptersNames)
            setStyle(NotificationCompat.BigTextStyle().bigText(chaptersNames))
            priority = NotificationCompat.PRIORITY_HIGH
            setGroup(Notifications.GROUP_NEW_CHAPTERS)
            setContentIntent(
                NotificationReceiver.openChapterPendingActivity(
                    context,
                    manga,
                    chapters.first(),
                ),
            )
            addAction(
                R.drawable.ic_eye_24dp,
                context.getString(R.string.mark_as_read),
                NotificationReceiver.markAsReadPendingBroadcast(
                    context,
                    manga,
                    chapters,
                    Notifications.ID_NEW_CHAPTERS,
                ),
            )
            addAction(
                R.drawable.ic_notification_book_24dp,
                context.getString(R.string.view_chapters),
                NotificationReceiver.openChapterPendingActivity(
                    context,
                    manga,
                    Notifications.ID_NEW_CHAPTERS,
                ),
            )
            if (chapters.size <= Downloader.CHAPTERS_PER_SOURCE_QUEUE_WARNING_THRESHOLD) {
                addAction(
                    android.R.drawable.stat_sys_download_done,
                    context.getString(R.string.download),
                    NotificationReceiver.downloadChaptersPendingBroadcast(
                        context,
                        manga,
                        chapters,
                        Notifications.ID_NEW_CHAPTERS,
                    ),
                )
            }
            setAutoCancel(true)
        }

    fun showQueueSizeWarningNotification() {
        Notifications.ensureChannelsCreated(context)
        val notification =
            context
                .notificationBuilder(Notifications.CHANNEL_LIBRARY_PROGRESS) {
                    setContentTitle(context.getString(R.string.warning))
                    setSmallIcon(R.drawable.ic_warning_white_24dp)
                    setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(R.string.notification_size_warning)))
                    setContentIntent(NotificationHandler.openUrl(context, HELP_WARNING_URL))
                    setTimeoutAfter(30000)
                }.build()

        context.notificationManager.notify(
            Notifications.ID_LIBRARY_SIZE_WARNING,
            notification,
        )
    }

    fun cancel() {
        scope.cancel()
    }

    @Synchronized
    fun cancelProgressNotification() {
        lastProgressNotificationTime = null
        context.notificationManager.cancel(Notifications.ID_LIBRARY_PROGRESS)
    }

    private fun getLibraryIntent(): PendingIntent {
        val intent =
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
        return PendingIntent.getActivity(
            context,
            Notifications.ID_LIBRARY_PROGRESS,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * Returns an intent to open the main activity.
     */
    private fun getNotificationIntent(): PendingIntent {
        val intent =
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                action = MainActivity.SHORTCUT_RECENTLY_UPDATED
            }
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    companion object {
        private const val MAX_CHAPTERS = 5
        private const val TITLE_MAX_LEN = 45
        private const val ICON_SIZE = 192
        private const val STATUS_ALERT_ID_MASK = 0x5A5A3C3C
        internal const val NOTIF_PROGRESS_INTERVAL_MS = 500L
        const val HELP_SKIPPED_URL = "https://mihon.app/docs/faq/library#why-is-my-global-update-skipping-entries"
        const val HELP_WARNING_URL = "https://mihon.app/docs/faq/library#why-am-i-warned-about-large-bulk-updates-and-downloads"
    }
}

internal fun shouldEmitProgressNotification(
    current: Int,
    total: Int,
    nowMs: Long,
    lastEmitMs: Long?,
    minIntervalMs: Long = LibraryUpdateNotifier.NOTIF_PROGRESS_INTERVAL_MS,
): Boolean {
    if (lastEmitMs == null) return true
    if (current == 0 || current >= total - 1) return true
    return nowMs - lastEmitMs >= minIntervalMs
}
