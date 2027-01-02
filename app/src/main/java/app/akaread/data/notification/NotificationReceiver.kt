package app.akaread.data.notification

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import app.akaread.R
import app.akaread.data.backup.BackupRestoreJob
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.Manga
import app.akaread.data.download.DownloadJob
import app.akaread.data.download.DownloadManager
import app.akaread.data.library.LibraryUpdateJob
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.updater.AppDownloadInstallJob
import app.akaread.extension.ExtensionInstallerJob
import app.akaread.source.SourceManager
import app.akaread.ui.main.MainActivity
import app.akaread.ui.manga.MangaDetailsController
import app.akaread.ui.more.AboutController
import app.akaread.ui.reader.ReaderActivity
import app.akaread.util.chapter.updateTrackChapterMarkedAsRead
import app.akaread.util.storage.DiskUtil
import app.akaread.util.storage.getUriCompat
import app.akaread.util.system.notificationManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.File
import app.akaread.BuildConfig.APPLICATION_ID as ID
import app.akaread.di.AppGraph
import app.akaread.di.fromAppGraph

class NotificationReceiver : BroadcastReceiver() {
    private val downloadManager: DownloadManager by fromAppGraph { it.downloadManager }

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        when (intent.action) {
            ACTION_DISMISS_NOTIFICATION -> dismissNotification(context, intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1))
            ACTION_RESUME_DOWNLOADS -> DownloadJob.start(context)
            ACTION_PAUSE_DOWNLOADS -> runAsync { downloadManager.pauseDownloads() }
            ACTION_CLEAR_DOWNLOADS -> runAsync { downloadManager.clearQueue(true) }
            ACTION_DELETE_IMAGE -> {
                val path = intent.getStringExtra(EXTRA_FILE_LOCATION) ?: return
                dismissNotification(context, intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1))
                val appContext = context.applicationContext
                runAsync { deleteImage(appContext, path) }
            }
            ACTION_CANCEL_LIBRARY_UPDATE -> {
                val appContext = context.applicationContext
                runAsync { cancelLibraryUpdate(appContext) }
            }
            ACTION_CANCEL_EXTENSION_UPDATE -> cancelExtensionUpdate(context)
            ACTION_CANCEL_UPDATE_DOWNLOAD -> cancelDownloadUpdate(context)
            ACTION_START_APP_UPDATE -> startAppUpdate(context, intent)
            ACTION_CANCEL_RESTORE -> cancelRestoreUpdate(context)
            ACTION_DISABLE_INCOGNITO -> {
                AppGraph.get().preferencesHelper.incognitoMode().set(false)
                dismissNotification(context, Notifications.ID_INCOGNITO_MODE)
            }
            ACTION_MARK_AS_READ -> {
                val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
                if (notificationId > -1) {
                    dismissNotification(
                        context,
                        notificationId,
                        intent.getIntExtra(EXTRA_GROUP_ID, 0),
                    )
                }
                val urls = intent.getStringArrayExtra(EXTRA_CHAPTER_URL) ?: return
                val mangaId = intent.getLongExtra(EXTRA_MANGA_ID, -1)
                runAsync { markAsRead(urls, mangaId) }
            }
            ACTION_DOWNLOAD_CHAPTER -> {
                val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
                if (notificationId > -1) {
                    dismissNotification(
                        context,
                        notificationId,
                        intent.getIntExtra(EXTRA_GROUP_ID, 0),
                    )
                }
                val urls = intent.getStringArrayExtra(EXTRA_CHAPTER_URL) ?: return
                val mangaId = intent.getLongExtra(EXTRA_MANGA_ID, -1)
                if (mangaId > -1) {
                    runAsync { downloadChapters(urls, mangaId) }
                }
            }
        }
    }

    private fun dismissNotification(
        context: Context,
        notificationId: Int,
    ) {
        context.notificationManager.cancel(notificationId)
    }

    private fun runAsync(block: suspend () -> Unit) {
        val pendingResult = goAsync()
        ioScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun deleteImage(
        context: Context,
        path: String,
    ) {
        val file = File(path)
        file.delete()

        DiskUtil.scanMedia(context, file)
    }

    private fun cancelLibraryUpdate(context: Context) {
        LibraryUpdateJob.stop(context)
    }

    private fun cancelExtensionUpdate(context: Context) {
        dismissNotification(context, Notifications.ID_EXTENSION_PROGRESS)
        ExtensionInstallerJob.stop(context)
    }

    private suspend fun markAsRead(
        chapterUrls: Array<String>,
        mangaId: Long,
    ) {
        val db: DatabaseHelper = AppGraph.get().databaseHelper
        val preferences: PreferencesHelper = AppGraph.get().preferencesHelper
        val manga = db.getManga(mangaId).executeAsBlocking() ?: return
        val source =
            if (preferences.removeAfterMarkedAsRead()) {
                val sourceManager: SourceManager = AppGraph.get().sourceManager
                sourceManager.awaitLoaded()
                sourceManager.get(manga.source)
            } else {
                null
            }
        val chapters =
            chapterUrls.mapNotNull { url ->
                val chapter = db.getChapter(url, mangaId).executeAsBlocking() ?: return@mapNotNull null
                chapter.read = true
                db.updateChapterProgress(chapter).executeAsBlocking()
                if (source != null) {
                    downloadManager.deleteChapters(listOf(chapter), manga, source)
                }
                chapter
            }
        if (chapters.isEmpty()) return
        val newLastChapter = chapters.maxByOrNull { it.chapter_number }
        LibraryUpdateJob.updateMutableFlow.tryEmit(manga.id)
        updateTrackChapterMarkedAsRead(db, preferences, newLastChapter, mangaId, 0)
    }

    private fun downloadChapters(
        chapterUrls: Array<String>,
        mangaId: Long,
    ) {
        val db: DatabaseHelper = AppGraph.get().databaseHelper
        val manga = db.getManga(mangaId).executeAsBlocking() ?: return
        val chapters = chapterUrls.mapNotNull { db.getChapter(it, mangaId).executeAsBlocking() }
        if (chapters.isNotEmpty()) {
            downloadManager.downloadChapters(manga, chapters)
        }
    }

    private fun cancelRestoreUpdate(context: Context) {
        BackupRestoreJob.stop(context)
    }

    private fun cancelDownloadUpdate(context: Context) {
        AppDownloadInstallJob.stop(context)
        dismissNotification(context, Notifications.ID_UPDATER)
    }

    private fun startAppUpdate(
        context: Context,
        intent: Intent,
    ) {
        val url = intent.getStringExtra(AppDownloadInstallJob.EXTRA_DOWNLOAD_URL) ?: return
        val notifyOnInstall =
            intent.getBooleanExtra(AppDownloadInstallJob.EXTRA_NOTIFY_ON_INSTALL, false)
        AppDownloadInstallJob.start(context, url, notifyOnInstall)
    }

    companion object {
        private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        private const val NAME = "NotificationReceiver"

        private const val ACTION_DELETE_IMAGE = "$ID.$NAME.DELETE_IMAGE"

        private const val ACTION_DISABLE_INCOGNITO = "$ID.DISABLE_INCOGNITO"

        private const val ACTION_CANCEL_LIBRARY_UPDATE = "$ID.$NAME.CANCEL_LIBRARY_UPDATE"

        private const val ACTION_CANCEL_EXTENSION_UPDATE = "$ID.$NAME.CANCEL_EXTENSION_UPDATE"

        private const val ACTION_CANCEL_UPDATE_DOWNLOAD = "$ID.$NAME.CANCEL_UPDATE_DOWNLOAD"

        private const val ACTION_START_APP_UPDATE = "$ID.$NAME.START_APP_UPDATE"

        private const val ACTION_MARK_AS_READ = "$ID.$NAME.MARK_AS_READ"
        private const val ACTION_DOWNLOAD_CHAPTER = "$ID.$NAME.ACTION_DOWNLOAD_CHAPTER"

        private const val ACTION_CANCEL_RESTORE = "$ID.$NAME.CANCEL_RESTORE"

        private const val EXTRA_FILE_LOCATION = "$ID.$NAME.FILE_LOCATION"

        private const val ACTION_RESUME_DOWNLOADS = "$ID.$NAME.ACTION_RESUME_DOWNLOADS"

        private const val ACTION_PAUSE_DOWNLOADS = "$ID.$NAME.ACTION_PAUSE_DOWNLOADS"

        private const val ACTION_CLEAR_DOWNLOADS = "$ID.$NAME.ACTION_CLEAR_DOWNLOADS"

        private const val ACTION_DISMISS_NOTIFICATION = "$ID.$NAME.ACTION_DISMISS_NOTIFICATION"

        private const val EXTRA_NOTIFICATION_ID = "$ID.$NAME.NOTIFICATION_ID"

        private const val EXTRA_GROUP_ID = "$ID.$NAME.EXTRA_GROUP_ID"

        private const val EXTRA_MANGA_ID = "$ID.$NAME.EXTRA_MANGA_ID"

        private const val EXTRA_CHAPTER_URL = "$ID.$NAME.EXTRA_CHAPTER_URL"

        internal fun resumeDownloadsPendingBroadcast(context: Context): PendingIntent {
            val intent =
                Intent(context, NotificationReceiver::class.java).apply {
                    action = ACTION_RESUME_DOWNLOADS
                }
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        internal fun pauseDownloadsPendingBroadcast(context: Context): PendingIntent {
            val intent =
                Intent(context, NotificationReceiver::class.java).apply {
                    action = ACTION_PAUSE_DOWNLOADS
                }
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        internal fun clearDownloadsPendingBroadcast(context: Context): PendingIntent {
            val intent =
                Intent(context, NotificationReceiver::class.java).apply {
                    action = ACTION_CLEAR_DOWNLOADS
                }
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        internal fun dismissNotificationPendingBroadcast(
            context: Context,
            notificationId: Int,
        ): PendingIntent {
            val intent =
                Intent(context, NotificationReceiver::class.java).apply {
                    action = ACTION_DISMISS_NOTIFICATION
                    putExtra(EXTRA_NOTIFICATION_ID, notificationId)
                }
            return PendingIntent.getBroadcast(
                context,
                notificationId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        internal fun dismissNotification(
            context: Context,
            notificationId: Int,
            groupId: Int? =
                null,
        ) {
            val groupKey =
                context.notificationManager.activeNotifications
                    .find {
                        it.id == notificationId
                    }?.groupKey
            if (groupId != null && groupId != 0 && groupKey != null && groupKey.isNotEmpty()) {
                val notifications =
                    context.notificationManager.activeNotifications.filter {
                        it.groupKey == groupKey
                    }
                if (notifications.size == 2) {
                    context.notificationManager.cancel(groupId)
                    return
                }
            }
            context.notificationManager.cancel(notificationId)
        }

        internal fun shareImagePendingBroadcast(
            context: Context,
            path: String,
            notificationId: Int,
        ): PendingIntent {
            val shareIntent =
                Intent(Intent.ACTION_SEND).apply {
                    val uri = File(path).getUriCompat(context)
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

        internal fun deleteImagePendingBroadcast(
            context: Context,
            path: String,
            notificationId: Int,
        ): PendingIntent {
            val intent =
                Intent(context, NotificationReceiver::class.java).apply {
                    action = ACTION_DELETE_IMAGE
                    putExtra(EXTRA_FILE_LOCATION, path)
                    putExtra(EXTRA_NOTIFICATION_ID, notificationId)
                }
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        internal fun openChapterPendingActivity(
            context: Context,
            manga: Manga,
            chapter: Chapter,
        ): PendingIntent {
            val newIntent = ReaderActivity.newIntent(context, manga, chapter)
            return PendingIntent.getActivity(
                context,
                manga.id.hashCode(),
                newIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        internal fun openUpdatePendingActivity(
            context: Context,
            notes: String,
            downloadLink: String,
            version: String = "",
        ): PendingIntent {
            val newIntent =
                Intent(context, MainActivity::class.java)
                    .setAction(MainActivity.SHORTCUT_UPDATE_NOTES)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(AboutController.NewUpdateDialogController.BODY_KEY, notes)
                    .putExtra(AboutController.NewUpdateDialogController.URL_KEY, downloadLink)
                    .putExtra(AboutController.NewUpdateDialogController.VERSION_KEY, version)
            return PendingIntent.getActivity(
                context,
                downloadLink.hashCode(),
                newIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        internal fun openChapterPendingActivity(
            context: Context,
            manga: Manga,
            groupId: Int,
        ): PendingIntent {
            val newIntent =
                Intent(context, MainActivity::class.java)
                    .setAction(MainActivity.SHORTCUT_MANGA)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(MangaDetailsController.MANGA_EXTRA, manga.id)
                    .putExtra("notificationId", manga.id.hashCode())
                    .putExtra("groupId", groupId)
            return PendingIntent.getActivity(
                context,
                manga.id.hashCode(),
                newIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        internal fun openErrorOrSkippedLogPendingActivity(
            context: Context,
            uri: Uri,
        ): PendingIntent {
            val intent =
                Intent().apply {
                    action = Intent.ACTION_VIEW
                    setDataAndType(uri, "text/plain")
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
                }
            return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        }

        internal fun openExtensionsPendingActivity(context: Context): PendingIntent {
            val newIntent =
                Intent(context, MainActivity::class.java)
                    .setAction(MainActivity.SHORTCUT_EXTENSIONS)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            return PendingIntent.getActivity(
                context,
                0,
                newIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        internal fun markAsReadPendingBroadcast(
            context: Context,
            manga: Manga,
            chapters: Array<Chapter>,
            groupId: Int,
        ): PendingIntent {
            val newIntent =
                Intent(context, NotificationReceiver::class.java).apply {
                    action = ACTION_MARK_AS_READ
                    putExtra(EXTRA_CHAPTER_URL, chapters.map { it.url }.toTypedArray())
                    putExtra(EXTRA_MANGA_ID, manga.id)
                    putExtra(EXTRA_NOTIFICATION_ID, manga.id.hashCode())
                    putExtra(EXTRA_GROUP_ID, groupId)
                }
            return PendingIntent.getBroadcast(
                context,
                manga.id.hashCode(),
                newIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        internal fun downloadChaptersPendingBroadcast(
            context: Context,
            manga: Manga,
            chapters: Array<Chapter>,
            groupId: Int,
        ): PendingIntent {
            val newIntent =
                Intent(context, NotificationReceiver::class.java).apply {
                    action = ACTION_DOWNLOAD_CHAPTER
                    putExtra(EXTRA_CHAPTER_URL, chapters.map { it.url }.toTypedArray())
                    putExtra(EXTRA_MANGA_ID, manga.id ?: -1L)
                    putExtra(EXTRA_NOTIFICATION_ID, manga.id.hashCode())
                    putExtra(EXTRA_GROUP_ID, groupId)
                }
            return PendingIntent.getBroadcast(
                context,
                manga.id.hashCode(),
                newIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        internal fun cancelLibraryUpdatePendingBroadcast(context: Context): PendingIntent {
            val intent =
                Intent(context, NotificationReceiver::class.java).apply {
                    action = ACTION_CANCEL_LIBRARY_UPDATE
                }
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        internal fun cancelExtensionUpdatePendingBroadcast(context: Context): PendingIntent {
            val intent =
                Intent(context, NotificationReceiver::class.java).apply {
                    action = ACTION_CANCEL_EXTENSION_UPDATE
                }
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        /**
         * Returns [PendingIntent] that opens the extensions controller and immediately runs
         * "update all". Installing extensions in the background can require showing UI (e.g. the
         * system package installer prompt for extensions not installed by this app), which is
         * blocked by background activity launch restrictions unless triggered by a direct user
         * gesture like this notification tap - so update-all always happens with the app in the
         * foreground rather than from a background job.
         *
         * @param context context of application
         */
        internal fun openExtensionsAndUpdateAllPendingActivity(context: Context): PendingIntent {
            val newIntent =
                Intent(context, MainActivity::class.java)
                    .setAction(MainActivity.SHORTCUT_EXTENSIONS)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(MainActivity.EXTRA_UPDATE_ALL_EXTENSIONS, true)
            return PendingIntent.getActivity(
                context,
                1,
                newIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        internal fun startAppUpdatePendingJob(
            context: Context,
            url: String,
            notifyOnInstall: Boolean = false,
        ): PendingIntent {
            val intent =
                Intent(context, NotificationReceiver::class.java).apply {
                    action = ACTION_START_APP_UPDATE
                    putExtra(AppDownloadInstallJob.EXTRA_DOWNLOAD_URL, url)
                    putExtra(AppDownloadInstallJob.EXTRA_NOTIFY_ON_INSTALL, notifyOnInstall)
                }
            return PendingIntent.getBroadcast(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        internal fun cancelUpdateDownloadPendingBroadcast(context: Context): PendingIntent {
            val intent =
                Intent(context, NotificationReceiver::class.java).apply {
                    action = ACTION_CANCEL_UPDATE_DOWNLOAD
                }
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        internal fun disableIncognitoPendingBroadcast(context: Context): PendingIntent {
            val intent =
                Intent(context, NotificationReceiver::class.java).apply {
                    action = ACTION_DISABLE_INCOGNITO
                }
            return PendingIntent.getBroadcast(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun shareFilePendingActivity(
            context: Context,
            uri: Uri,
            mimeType: String,
            notificationId: Int,
        ): PendingIntent {
            val sendIntent =
                Intent(Intent.ACTION_SEND).apply {
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri(null, uri)
                    type = mimeType
                    flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                }
            val chooserIntent =
                Intent.createChooser(sendIntent, context.getString(R.string.share)).apply {
                    clipData = ClipData.newRawUri(null, uri)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            return PendingIntent.getActivity(
                context,
                notificationId,
                chooserIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        internal fun shareBackupPendingActivity(
            context: Context,
            uri: Uri,
            notificationId: Int,
        ): PendingIntent = shareFilePendingActivity(context, uri, "application/x-protobuf+gzip", notificationId)

        internal fun shareCrashLogPendingActivity(
            context: Context,
            uri: Uri,
            notificationId: Int,
        ): PendingIntent = shareFilePendingActivity(context, uri, "text/plain", notificationId)

        internal fun cancelRestorePendingBroadcast(
            context: Context,
            notificationId: Int,
        ): PendingIntent {
            val intent =
                Intent(context, NotificationReceiver::class.java).apply {
                    action = ACTION_CANCEL_RESTORE
                    putExtra(EXTRA_NOTIFICATION_ID, notificationId)
                }
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }
}
