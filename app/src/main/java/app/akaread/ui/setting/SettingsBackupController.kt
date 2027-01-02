package app.akaread.ui.setting

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.preference.PreferenceScreen
import com.hippo.unifile.UniFile
import app.akaread.R
import app.akaread.data.backup.BackupConst
import app.akaread.data.backup.BackupCreatorJob
import app.akaread.data.backup.BackupFileValidator
import app.akaread.data.backup.BackupRestoreJob
import app.akaread.data.backup.models.Backup
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.export.LibraryExporter
import app.akaread.data.preference.PreferenceKeys
import app.akaread.data.storage.StorageManager
import app.akaread.data.sync.CloudSyncCoordinator
import app.akaread.data.sync.CloudSyncJob
import app.akaread.data.sync.KoSyncClient
import app.akaread.data.sync.WebDavConfig
import app.akaread.source.SourceManager
import eu.kanade.tachiyomi.source.online.HttpSource
import app.akaread.ui.download.OfflineLibraryController
import app.akaread.ui.main.MainActivity
import app.akaread.ui.setting.compose.ComposeSettingsController
import app.akaread.ui.setting.compose.backupsettings.BackupSettingsScreen
import app.akaread.ui.setting.compose.backupsettings.CloudSyncUiState
import app.akaread.ui.setting.compose.backupsettings.StorageBreakdownController
import app.akaread.ui.setting.compose.collectAsState
import app.akaread.util.view.withFadeTransaction
import app.akaread.util.storage.DiskUtil
import app.akaread.util.system.DeviceUtil
import app.akaread.util.system.materialAlertDialog
import app.akaread.util.system.openInBrowser
import app.akaread.di.AppGraph
import app.akaread.util.system.timeSpanFromNow
import app.akaread.util.system.toast
import app.akaread.util.view.requestFilePermissionsSafe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsBackupController : ComposeSettingsController() {
    override val settingsTitleRes: Int = R.string.backup_and_restore

    private var backupFlags = 0

    private var exportOptions = LibraryExporter.ExportOptions()

    private var createBackupLauncher: ActivityResultLauncher<Intent>? = null

    private var restoreBackupLauncher: ActivityResultLauncher<Intent>? = null

    private var backupsDirectoryLauncher: ActivityResultLauncher<Intent>? = null

    private var storageDirectoryLauncher: ActivityResultLauncher<Uri?>? = null

    private var exportLibraryLauncher: ActivityResultLauncher<String>? = null

    private var backupValidateJob: Job? = null

    private var pendingGoogleDriveCodeVerifier: String? = null

    @Composable
    override fun ComposeContent() {
        LaunchedEffect(Unit) {
            requestFilePermissionsSafe(500, preferences)
        }
        val baseStorageDirectory by preferences.baseStorageDirectory().collectAsState()
        val backupInterval by preferences.backupInterval().collectAsState()
        val backupsDirectory by preferences.backupsDirectory().collectAsState()
        val numberOfBackups by preferences.numberOfBackups().collectAsState()
        val lastAutoBackupTimestamp by preferences.lastAutoBackupTimestamp().collectAsState()
        val syncYomiHost by preferences.syncYomiHost().collectAsState()
        val syncYomiApiKey by preferences.syncYomiApiKey().collectAsState()
        val webDavUrl by preferences.webDavUrl().collectAsState()
        val webDavUsername by preferences.webDavUsername().collectAsState()
        val webDavPassword by preferences.webDavPassword().collectAsState()
        val webDavRemotePath by preferences.webDavRemotePath().collectAsState()
        val koSyncServerUrl by preferences.koSyncServerUrl().collectAsState()
        val koSyncUsername by preferences.koSyncUsername().collectAsState()
        val koSyncPasswordHash by preferences.koSyncPasswordHash().collectAsState()
        val koSyncDeviceName by preferences.koSyncDeviceName().collectAsState()
        val googleDriveClientId by preferences.googleDriveClientId().collectAsState()
        val googleDriveAccessToken by preferences.googleDriveAccessToken().collectAsState()
        val googleDriveRefreshToken by preferences.googleDriveRefreshToken().collectAsState()
        val syncExcludeDevicePrefs by preferences.syncExcludeDevicePreferences().collectAsState()
        val context = LocalContext.current
        val usingUnifiedStorage = baseStorageDirectory.isNotBlank()
        val formattedBaseStoragePath =
            if (usingUnifiedStorage) DiskUtil.formattedPath(context, baseStorageDirectory) else ""
        val storageLocationSummary =
            formattedBaseStoragePath.ifBlank { stringResource(R.string.storage_location_unset) }
        val backupsDirectorySummary =
            if (usingUnifiedStorage) {
                "$formattedBaseStoragePath/${StorageManager.AUTOMATIC_BACKUPS_PATH}"
            } else {
                UniFile.fromUri(context, backupsDirectory.toUri())?.filePath?.let { "$it/automatic" }
                    ?: backupsDirectory
            }
        val lastAutoBackupSummary =
            if (lastAutoBackupTimestamp > 0L) {
                lastAutoBackupTimestamp.timeSpanFromNow(context, preferences, includeTime = true)
            } else {
                stringResource(R.string.never)
            }

        val createLauncher =
            rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                val activity = activity
                if (activity != null && result.resultCode == Activity.RESULT_OK) {
                    val uri = result.data?.data
                    if (uri == null) {
                        activity.toast(R.string.backup_restore_invalid_uri)
                    } else {
                        takePersistableUriPermission(activity, uri)
                        (activity as? MainActivity)?.showNotificationPermissionPrompt(true)
                        activity.toast(R.string.creating_backup)
                        BackupCreatorJob.startNow(activity, uri, backupFlags)
                    }
                }
            }
        val restoreLauncher =
            rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                val activity = activity
                if (activity != null && result.resultCode == Activity.RESULT_OK) {
                    val uri = result.data?.data
                    if (uri == null) {
                        activity.toast(R.string.backup_restore_invalid_uri)
                    } else {
                        (activity as? MainActivity)?.showNotificationPermissionPrompt(true)
                        showBackupRestoreDialog(uri)
                    }
                }
            }
        val directoryLauncher =
            rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                val activity = activity
                if (activity != null && result.resultCode == Activity.RESULT_OK) {
                    val uri = result.data?.data
                    if (uri == null) {
                        activity.toast(R.string.backup_restore_invalid_uri)
                    } else {
                        takePersistableUriPermission(activity, uri)
                        preferences.backupsDirectory().set(uri.toString())
                    }
                }
            }

        val storageLauncher =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                val activity = activity
                if (activity != null && uri != null) {
                    takePersistableUriPermission(activity, uri)
                    preferences.baseStorageDirectory().set(uri.toString())
                }
            }

        val exportLauncher =
            rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
                if (uri != null) {
                    exportLibraryToCsv(uri, exportOptions)
                }
            }

        SideEffect {
            createBackupLauncher = createLauncher
            restoreBackupLauncher = restoreLauncher
            backupsDirectoryLauncher = directoryLauncher
            storageDirectoryLauncher = storageLauncher
            exportLibraryLauncher = exportLauncher
        }

        BackupSettingsScreen(
            storageLocationSummary = storageLocationSummary,
            onStorageLocationClick = ::onStorageDirectoryClick,
            onStorageBreakdownClick = { router.pushController(StorageBreakdownController().withFadeTransaction()) },
            onReindexDownloadsClick = {
                AppGraph.get().downloadManager.refreshCache()
                activity?.toast(R.string.storage_reindex_started)
            },
            onOfflineLibraryClick = { router.pushController(OfflineLibraryController().withFadeTransaction()) },
            onCreateBackupClick = ::onCreateBackupClick,
            onRestoreBackupClick = ::onRestoreBackupClick,
            onExportLibraryConfirm = ::onExportLibraryConfirm,
            backupInterval = backupInterval,
            onBackupIntervalChange = { interval ->
                preferences.backupInterval().set(interval)
                if (interval > 0) {
                    (activity as? MainActivity)?.showNotificationPermissionPrompt(true)
                }
                BackupCreatorJob.setupTask(context, interval)
            },
            backupsDirectorySummary = backupsDirectorySummary,
            backupsDirectoryEnabled = !usingUnifiedStorage,
            onBackupsDirectoryClick = ::onBackupsDirectoryClick,
            numberOfBackups = numberOfBackups,
            onNumberOfBackupsChange = { preferences.numberOfBackups().set(it) },
            lastAutoBackupSummary = lastAutoBackupSummary,
            cloudSyncState =
                CloudSyncUiState(
                    syncYomiHost = syncYomiHost,
                    syncYomiApiKey = syncYomiApiKey,
                    webDavUrl = webDavUrl,
                    webDavUsername = webDavUsername,
                    webDavPassword = webDavPassword,
                    webDavRemotePath = webDavRemotePath,
                    koSyncServerUrl = koSyncServerUrl,
                    koSyncUsername = koSyncUsername,
                    koSyncHasPassword = koSyncPasswordHash.isNotBlank(),
                    koSyncDeviceName = koSyncDeviceName,
                    googleDriveClientId = googleDriveClientId,
                    googleDriveConnected =
                        googleDriveAccessToken.isNotBlank() ||
                            (googleDriveClientId.isNotBlank() && googleDriveRefreshToken.isNotBlank()),
                    excludeDevicePreferences = syncExcludeDevicePrefs,
                ),
            onSaveSyncYomi = ::onSaveSyncYomi,
            onSaveWebDav = ::onSaveWebDav,
            onSaveKoSync = ::onSaveKoSync,
            onLaunchGoogleDriveAuth = ::onLaunchGoogleDriveAuth,
            onCompleteGoogleDriveAuth = ::onCompleteGoogleDriveAuth,
            onDisconnectGoogleDrive = ::onDisconnectGoogleDrive,
            onExcludeDevicePreferencesChange = { preferences.syncExcludeDevicePreferences().set(it) },
            onSyncNowClick = ::onSyncNowClick,
            contentPadding = contentPaddingValues(),
        )
    }

    // Settings search indexes via setupPreferenceScreen; the Compose UI path never calls it.
    override fun setupPreferenceScreen(screen: PreferenceScreen) =
        screen.apply {
            titleRes = R.string.backup_and_restore

            preferenceCategory {
                titleRes = R.string.storage

                preference {
                    key = PreferenceKeys.baseStorageDirectory
                    titleRes = R.string.storage_location
                    summaryRes = R.string.storage_location_info
                }
                preference {
                    key = "pref_storage_breakdown"
                    titleRes = R.string.storage_breakdown_title
                    summaryRes = R.string.storage_breakdown_summary
                }
                preference {
                    key = "pref_reindex_downloads"
                    titleRes = R.string.storage_reindex_downloads
                    summaryRes = R.string.storage_reindex_downloads_summary
                }
                preference {
                    key = "pref_offline_library"
                    titleRes = R.string.storage_offline_library_title
                    summaryRes = R.string.storage_offline_library_summary
                }
                preference {
                    key = "pref_calibre_wireless_push"
                    titleRes = R.string.couch_calibre_wireless_title
                    summaryRes = R.string.couch_calibre_wireless_summary
                }
            }

            preference {
                key = "pref_create_backup"
                titleRes = R.string.create_backup
                summaryRes = R.string.can_be_used_to_restore
            }
            preference {
                key = "pref_restore_backup"
                titleRes = R.string.restore_backup
                summaryRes = R.string.restore_from_backup_file
            }
            preference {
                key = "pref_export_library_csv"
                titleRes = R.string.export_library_csv
                summaryRes = R.string.export_library_csv_summary
            }

            preferenceCategory {
                titleRes = R.string.automatic_backups

                intListPreference(activity) {
                    bindTo(preferences.backupInterval())
                    titleRes = R.string.backup_frequency
                    entriesRes =
                        arrayOf(
                            R.string.manual,
                            R.string.every_1_hour,
                            R.string.every_6_hours,
                            R.string.every_12_hours,
                            R.string.daily,
                            R.string.every_2_days,
                            R.string.weekly,
                        )
                    entryValues = listOf(0, 1, 6, 12, 24, 48, 168)
                }
                preference {
                    bindTo(preferences.backupsDirectory())
                    titleRes = R.string.backup_location

                    visibleIf(preferences.backupInterval()) { it > 0 }
                }
                intListPreference(activity) {
                    bindTo(preferences.numberOfBackups())
                    titleRes = R.string.max_auto_backups
                    entries = (1..12).map(Int::toString)
                    entryRange = 1..12

                    visibleIf(preferences.backupInterval()) { it > 0 }
                }
            }

            preferenceCategory {
                titleRes = R.string.pref_category_sync

                preference {
                    key = PreferenceKeys.syncYomiHost
                    titleRes = R.string.pref_sync_syncyomi_v2
                }
                preference {
                    key = PreferenceKeys.webDavUrl
                    titleRes = R.string.pref_sync_webdav
                }
                preference {
                    key = PreferenceKeys.koSyncServerUrl
                    titleRes = R.string.pref_sync_kosync
                }
                preference {
                    key = PreferenceKeys.googleDriveClientId
                    titleRes = R.string.pref_sync_google_drive
                }
                switchPreference {
                    key = PreferenceKeys.syncExcludeDevicePreferences
                    titleRes = R.string.pref_sync_exclude_device_prefs
                    summaryRes = R.string.pref_sync_exclude_device_prefs_summary
                }
                preference {
                    key = "pref_cloud_sync_now"
                    title = "Sync Now"
                }
            }

            infoPreference(R.string.backup_info)
        }

    private fun onCreateBackupClick() {
        val context = activity ?: applicationContext ?: return
        if (DeviceUtil.isMiui && DeviceUtil.isMiuiOptimizationDisabled()) {
            context.toast(R.string.restore_miui_warning, Toast.LENGTH_LONG)
        }

        if (!BackupCreatorJob.isManualJobRunning(context)) {
            showBackupCreateDialog()
        } else {
            context.toast(R.string.backup_in_progress)
        }
    }

    private fun onRestoreBackupClick() {
        val context = activity ?: applicationContext ?: return
        if (DeviceUtil.isMiui && DeviceUtil.isMiuiOptimizationDisabled()) {
            context.toast(R.string.restore_miui_warning, Toast.LENGTH_LONG)
        }

        if (!BackupRestoreJob.isRunning(context)) {
            (activity as? MainActivity)?.getExtensionUpdates(true)
            val intent = Intent(Intent.ACTION_GET_CONTENT)
            intent.addCategory(Intent.CATEGORY_OPENABLE)
            intent.type = "*/*"
            val title = applicationContext?.getString(R.string.select_backup_file)
            val chooser = Intent.createChooser(intent, title)
            launchFilePicker(restoreBackupLauncher, chooser)
        } else {
            context.toast(R.string.restore_in_progress)
        }
    }

    private fun onStorageDirectoryClick() {
        launchFilePicker(storageDirectoryLauncher, null)
    }

    private fun onExportLibraryConfirm(options: LibraryExporter.ExportOptions) {
        exportOptions = options
        launchFilePicker(exportLibraryLauncher, LibraryExporter.getExportFilename())
    }

    private fun takePersistableUriPermission(
        activity: Activity,
        uri: Uri,
    ) {
        val flags =
            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching {
            activity.contentResolver.takePersistableUriPermission(uri, flags)
        }
    }

    private fun <T> launchFilePicker(
        launcher: ActivityResultLauncher<T>?,
        input: T,
    ) {
        try {
            if (launcher != null) {
                launcher.launch(input)
            } else {
                activity?.toast(R.string.file_picker_error)
            }
        } catch (_: ActivityNotFoundException) {
            activity?.toast(R.string.file_picker_error)
        }
    }

    private fun exportLibraryToCsv(
        uri: Uri,
        options: LibraryExporter.ExportOptions,
    ) {
        val appContext = applicationContext ?: activity?.applicationContext ?: return
        viewScope.launch {
            try {
                val entries =
                    withContext(Dispatchers.IO) {
                        val db: DatabaseHelper = AppGraph.get().databaseHelper
                        val sourceManager: SourceManager = AppGraph.get().sourceManager
                        db.getFavoriteMangas().executeAsBlocking().map { manga ->
                            val source = sourceManager.getOrStub(manga.source)
                            val url =
                                when (source) {
                                    is HttpSource ->
                                        try {
                                            source.getMangaUrl(manga)
                                        } catch (_: Exception) {
                                            manga.url
                                        }
                                    else -> manga.url
                                }
                            LibraryExporter.ExportEntry(
                                title = manga.title,
                                author = manga.author,
                                artist = manga.artist,
                                source = source.name,
                                url = url,
                            )
                        }
                    }
                LibraryExporter.exportToCsv(appContext, uri, entries, options)
                appContext.toast(R.string.export_library_complete)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                appContext.toast(R.string.export_library_failed)
            }
        }
    }

    private fun onBackupsDirectoryClick() {
        launchFilePicker(backupsDirectoryLauncher, Intent(Intent.ACTION_OPEN_DOCUMENT_TREE))
    }

    private fun onSaveSyncYomi(
        host: String,
        apiKey: String,
    ) {
        val trimmedHost = host.trim()
        val trimmedKey = apiKey.trim()
        if (trimmedHost != preferences.syncYomiHost().get()) {
            preferences.syncYomiCursor().set("")
        }
        preferences.syncYomiHost().set(trimmedHost)
        preferences.syncYomiApiKey().set(trimmedKey)
        scheduleCloudSyncIfConfigured()
        activity?.toast("SyncYomi settings saved")
    }

    private fun onSaveWebDav(
        url: String,
        username: String,
        password: String,
        remotePath: String,
    ) {
        val trimmedUrl = url.trim()
        val normalizedPath = remotePath.trim().ifBlank { WebDavConfig.DEFAULT_REMOTE_FILENAME }
        if (trimmedUrl != preferences.webDavUrl().get() || normalizedPath != preferences.webDavRemotePath().get()) {
            preferences.webDavLastEtag().set("")
        }
        preferences.webDavUrl().set(trimmedUrl)
        preferences.webDavUsername().set(username.trim())
        preferences.webDavPassword().set(password)
        preferences.webDavRemotePath().set(normalizedPath)
        scheduleCloudSyncIfConfigured()
        activity?.toast("WebDAV settings saved")
    }

    private fun onSaveKoSync(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String,
    ) {
        val trimmedUrl = serverUrl.trim()
        val trimmedUser = username.trim()
        preferences.koSyncServerUrl().set(trimmedUrl)
        preferences.koSyncUsername().set(trimmedUser)
        preferences.koSyncDeviceName().set(deviceName.trim())
        when {
            password.isNotEmpty() -> preferences.koSyncPasswordHash().set(KoSyncClient.hashPassword(password))
            trimmedUrl.isBlank() && trimmedUser.isBlank() -> preferences.koSyncPasswordHash().set("")
        }
        scheduleCloudSyncIfConfigured()
        activity?.toast("KOSync settings saved")
    }

    private fun onLaunchGoogleDriveAuth(
        clientId: String,
        redirectUri: String,
    ) {
        val appContext = applicationContext ?: activity?.applicationContext ?: return
        val trimmedClientId = clientId.trim()
        val trimmedRedirectUri = redirectUri.trim().ifBlank { CloudSyncCoordinator.DEFAULT_GOOGLE_DRIVE_REDIRECT_URI }
        if (trimmedClientId.isBlank()) {
            activity?.toast("Enter a Google Drive OAuth client ID")
            return
        }
        preferences.googleDriveClientId().set(trimmedClientId)
        val authRequest =
            CloudSyncCoordinator
                .fromAppGraph(appContext)
                .buildGoogleDriveAuthRequest(trimmedClientId, trimmedRedirectUri)
        pendingGoogleDriveCodeVerifier = authRequest.codeVerifier
        activity?.openInBrowser(authRequest.authorizationUrl)
    }

    private fun onCompleteGoogleDriveAuth(
        clientId: String,
        redirectUri: String,
        authCode: String,
    ) {
        val appContext = applicationContext ?: activity?.applicationContext ?: return
        val trimmedClientId = clientId.trim()
        val trimmedRedirectUri = redirectUri.trim().ifBlank { CloudSyncCoordinator.DEFAULT_GOOGLE_DRIVE_REDIRECT_URI }
        val trimmedCode = authCode.trim()
        val coordinator = CloudSyncCoordinator.fromAppGraph(appContext)
        val verifier = pendingGoogleDriveCodeVerifier?.takeIf { it.isNotBlank() } ?: coordinator.pendingGoogleDriveCodeVerifier()
        if (trimmedClientId.isBlank() || trimmedCode.isBlank() || verifier.isBlank()) {
            activity?.toast("Launch browser authorization first, then paste the code")
            return
        }
        preferences.googleDriveClientId().set(trimmedClientId)
        viewScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    coordinator.completeGoogleDriveAuth(
                        clientId = trimmedClientId,
                        redirectUri = trimmedRedirectUri,
                        authorizationCode = trimmedCode,
                        codeVerifier = verifier,
                    )
                }
                pendingGoogleDriveCodeVerifier = null
                scheduleCloudSyncIfConfigured()
                activity?.toast("Google Drive connected")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                activity?.toast(e.message ?: "Google Drive authorization failed")
            }
        }
    }

    private fun onDisconnectGoogleDrive() {
        val appContext = applicationContext ?: activity?.applicationContext ?: return
        CloudSyncCoordinator.fromAppGraph(appContext).disconnectGoogleDrive()
        pendingGoogleDriveCodeVerifier = null
        scheduleCloudSyncIfConfigured()
        activity?.toast("Google Drive disconnected")
    }

    private fun onSyncNowClick() {
        val context = activity ?: applicationContext ?: return
        if (!hasConfiguredCloudSyncBackend()) {
            context.toast("Configure a cloud sync backend first")
            return
        }
        CloudSyncJob.startNow(context)
        context.toast("Cloud sync started")
    }

    private fun scheduleCloudSyncIfConfigured() {
        val appContext = applicationContext ?: activity?.applicationContext ?: return
        if (hasConfiguredCloudSyncBackend()) {
            CloudSyncJob.setupTask(appContext)
        } else {
            CloudSyncJob.setupTask(appContext, intervalHours = 0L)
        }
    }

    private fun hasConfiguredCloudSyncBackend(): Boolean =
        (preferences.syncYomiHost().get().isNotBlank() && preferences.syncYomiApiKey().get().isNotBlank()) ||
            preferences.webDavUrl().get().isNotBlank() ||
            (
                preferences.koSyncServerUrl().get().isNotBlank() &&
                    preferences.koSyncUsername().get().isNotBlank() &&
                    preferences.koSyncPasswordHash().get().isNotBlank()
            ) ||
            preferences.googleDriveAccessToken().get().isNotBlank() ||
            (
                preferences.googleDriveClientId().get().isNotBlank() &&
                    preferences.googleDriveRefreshToken().get().isNotBlank()
            )

    override fun onCreateOptionsMenu(
        menu: Menu,
        inflater: MenuInflater,
    ) {
        inflater.inflate(R.menu.settings_backup, menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_backup_help -> activity?.openInBrowser(HELP_URL)
        }
        return super.onOptionsItemSelected(item)
    }

    fun createBackup(flags: Int) {
        backupFlags = flags
        val intent =
            Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/*")
                .putExtra(Intent.EXTRA_TITLE, Backup.getBackupFilename())
        launchFilePicker(createBackupLauncher, intent)
    }

    private fun showBackupCreateDialog() {
        val activity = activity ?: return
        val options =
            arrayOf(
                R.string.library_entries,
                R.string.categories,
                R.string.chapters,
                R.string.tracking,
                R.string.history,
                R.string.custom_manga_info,
                R.string.all_read_manga,
                R.string.app_settings,
                R.string.source_settings,
                R.string.extension_repos,
                R.string.private_settings,
            ).map { activity.getString(it) }
        val privateSettingsIndex = options.lastIndex

        activity
            .materialAlertDialog()
            .setTitle(R.string.what_should_backup)
            .setMultiChoiceItems(
                options.toTypedArray(),
                List(options.size) { index -> index != privateSettingsIndex }.toBooleanArray(),
            ) { dialog, _, _ ->
                val listView = (dialog as AlertDialog).listView
                val canCreate = listOf(0, 1, 7, 8, 9).any { listView.isItemChecked(it) }
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = canCreate
            }.setPositiveButton(R.string.create) { dialog, _ ->
                val listView = (dialog as AlertDialog).listView
                var flags = 0
                for (i in 0 until listView.count) {
                    if (listView.isItemChecked(i)) {
                        when (i) {
                            0 -> flags = flags or BackupConst.BACKUP_LIBRARY
                            1 -> flags = flags or BackupConst.BACKUP_CATEGORY
                            2 -> flags = flags or BackupConst.BACKUP_CHAPTER
                            3 -> flags = flags or BackupConst.BACKUP_TRACK
                            4 -> flags = flags or BackupConst.BACKUP_HISTORY
                            5 -> flags = flags or BackupConst.BACKUP_CUSTOM_INFO
                            6 -> flags = flags or BackupConst.BACKUP_READ_MANGA
                            7 -> flags = flags or BackupConst.BACKUP_APP_PREFS
                            8 -> flags = flags or BackupConst.BACKUP_SOURCE_PREFS
                            9 -> flags = flags or BackupConst.BACKUP_EXTENSION_REPOS
                            10 -> flags = flags or BackupConst.BACKUP_PRIVATE_PREFS
                        }
                    }
                }
                createBackup(flags)
            }.setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showBackupRestoreDialog(uri: Uri) {
        val appContext = applicationContext ?: activity?.applicationContext ?: return

        backupValidateJob?.cancel()
        backupValidateJob =
            viewScope.launch {
                try {
                    val results =
                        withContext(Dispatchers.IO) {
                            BackupFileValidator().validate(appContext, uri)
                        }
                    val hostActivity = activity ?: return@launch
                    if (hostActivity.isFinishing || hostActivity.isDestroyed) return@launch

                    var message = hostActivity.getString(R.string.restore_content_full)
                    if (results.missingSources.isNotEmpty()) {
                        message += "\n\n${hostActivity.getString(R.string.restore_missing_sources)}\n${
                            results.missingSources.joinToString(
                                "\n",
                            ) { "- $it" }
                        }"
                    }
                    if (results.missingTrackers.isNotEmpty()) {
                        message += "\n\n${hostActivity.getString(R.string.restore_missing_trackers)}\n${
                            results.missingTrackers.joinToString(
                                "\n",
                            ) { "- $it" }
                        }"
                    }

                    hostActivity
                        .materialAlertDialog()
                        .setTitle(R.string.restore_backup)
                        .setMessage(message)
                        .setPositiveButton(R.string.restore) { _, _ ->
                            showRestoreOptionsDialog(uri)
                        }.setNegativeButton(android.R.string.cancel, null)
                        .show()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val hostActivity = activity ?: return@launch
                    if (hostActivity.isFinishing || hostActivity.isDestroyed) return@launch
                    hostActivity
                        .materialAlertDialog()
                        .setTitle(R.string.invalid_backup_file)
                        .setMessage(e.message)
                        .setPositiveButton(android.R.string.cancel, null)
                        .show()
                }
            }
    }

    private fun showRestoreOptionsDialog(uri: Uri) {
        val activity = activity ?: return
        val options =
            arrayOf(
                R.string.library_entries,
                R.string.categories,
                R.string.app_settings,
                R.string.extension_repos,
                R.string.source_settings,
            ).map { activity.getString(it) }

        activity
            .materialAlertDialog()
            .setTitle(R.string.what_should_restore)
            .setMultiChoiceItems(
                options.toTypedArray(),
                options.map { true }.toBooleanArray(),
            ) { dialog, _, _ ->
                val listView = (dialog as AlertDialog).listView
                val anyChecked = (0 until listView.count).any { listView.isItemChecked(it) }
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = anyChecked
            }.setPositiveButton(R.string.restore) { dialog, _ ->
                val listView = (dialog as AlertDialog).listView
                var flags = 0
                for (i in 0 until listView.count) {
                    if (listView.isItemChecked(i)) {
                        when (i) {
                            0 -> flags = flags or BackupConst.RESTORE_LIBRARY
                            1 -> flags = flags or BackupConst.RESTORE_CATEGORY
                            2 -> flags = flags or BackupConst.RESTORE_APP_PREFS
                            3 -> flags = flags or BackupConst.RESTORE_EXTENSION_REPOS
                            4 -> flags = flags or BackupConst.RESTORE_SOURCE_PREFS
                        }
                    }
                }
                val context = applicationContext
                if (context != null) {
                    activity.toast(R.string.restoring_backup)
                    BackupRestoreJob.start(context, uri, flags)
                }
            }.setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}

private const val HELP_URL = "https://mihon.app/docs/guides/backups"
