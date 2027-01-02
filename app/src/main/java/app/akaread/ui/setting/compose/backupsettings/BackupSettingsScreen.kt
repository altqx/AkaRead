package app.akaread.ui.setting.compose.backupsettings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.data.export.LibraryExporter
import app.akaread.data.preference.PreferenceKeys
import app.akaread.data.sync.CloudSyncCoordinator
import app.akaread.data.sync.WebDavConfig
import app.akaread.ui.setting.compose.ClickPreferenceRow
import app.akaread.ui.setting.compose.InfoBannerCard
import app.akaread.ui.setting.compose.ListPreferenceRow
import app.akaread.ui.setting.compose.MultiChoiceDialog
import app.akaread.ui.setting.compose.SegmentedPreferenceGroup
import app.akaread.ui.setting.compose.SingleChoiceDialog
import app.akaread.ui.setting.compose.SwitchPreferenceRow
import app.akaread.ui.setting.compose.rememberScrollToKeyEffect
import app.akaread.util.storage.DiskUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class CloudSyncUiState(
    val syncYomiHost: String = "",
    val syncYomiApiKey: String = "",
    val webDavUrl: String = "",
    val webDavUsername: String = "",
    val webDavPassword: String = "",
    val webDavRemotePath: String = WebDavConfig.DEFAULT_REMOTE_FILENAME,
    val koSyncServerUrl: String = "",
    val koSyncUsername: String = "",
    val koSyncHasPassword: Boolean = false,
    val koSyncDeviceName: String = "",
    val googleDriveClientId: String = "",
    val googleDriveConnected: Boolean = false,
    val excludeDevicePreferences: Boolean = true,
) {
    val isSyncYomiConfigured: Boolean
        get() = syncYomiHost.isNotBlank() && syncYomiApiKey.isNotBlank()

    val isWebDavConfigured: Boolean
        get() = webDavUrl.isNotBlank()

    val isKoSyncConfigured: Boolean
        get() = koSyncServerUrl.isNotBlank() && koSyncUsername.isNotBlank() && koSyncHasPassword

    val hasAnyConfiguredBackend: Boolean
        get() = isSyncYomiConfigured || isWebDavConfigured || isKoSyncConfigured || googleDriveConnected
}

@Composable
fun BackupSettingsScreen(
    storageLocationSummary: String,
    onStorageLocationClick: () -> Unit,
    onStorageBreakdownClick: () -> Unit = {},
    onReindexDownloadsClick: () -> Unit = {},
    onOfflineLibraryClick: () -> Unit = {},
    onCreateBackupClick: () -> Unit,
    onRestoreBackupClick: () -> Unit,
    onExportLibraryConfirm: (LibraryExporter.ExportOptions) -> Unit,
    backupInterval: Int,
    onBackupIntervalChange: (Int) -> Unit,
    backupsDirectorySummary: String,
    backupsDirectoryEnabled: Boolean,
    onBackupsDirectoryClick: () -> Unit,
    numberOfBackups: Int,
    onNumberOfBackupsChange: (Int) -> Unit,
    lastAutoBackupSummary: String,
    cloudSyncState: CloudSyncUiState = CloudSyncUiState(),
    onSaveSyncYomi: (String, String) -> Unit = { _, _ -> },
    onSaveWebDav: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onSaveKoSync: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onLaunchGoogleDriveAuth: (String, String) -> Unit = { _, _ -> },
    onCompleteGoogleDriveAuth: (String, String, String) -> Unit = { _, _, _ -> },
    onDisconnectGoogleDrive: () -> Unit = {},
    onExcludeDevicePreferencesChange: (Boolean) -> Unit = {},
    onSyncNowClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val context = LocalContext.current
    var showIntervalDialog by remember { mutableStateOf(false) }
    var showNumberOfBackupsDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showCalibreDialog by remember { mutableStateOf(false) }
    var showSyncYomiDialog by remember { mutableStateOf(false) }
    var showWebDavDialog by remember { mutableStateOf(false) }
    var showKoSyncDialog by remember { mutableStateOf(false) }
    var showGoogleDriveDialog by remember { mutableStateOf(false) }

    val storageUsages by
        produceState(emptyList<StorageUsage>(), context) {
            value =
                withContext(Dispatchers.IO) {
                    DiskUtil.getExternalStorages(context).map { dir ->
                        StorageUsage(
                            path = dir.absolutePath,
                            availableBytes = DiskUtil.getAvailableStorageSpace(dir),
                            totalBytes = DiskUtil.getTotalStorageSpace(dir),
                        )
                    }
                }
        }

    val intervalOptions =
        listOf(
            0 to stringResource(R.string.manual),
            1 to stringResource(R.string.every_1_hour),
            6 to stringResource(R.string.every_6_hours),
            12 to stringResource(R.string.every_12_hours),
            24 to stringResource(R.string.daily),
            48 to stringResource(R.string.every_2_days),
            168 to stringResource(R.string.weekly),
        )
    val numberOfBackupsOptions = (1..12).map { it to it.toString() }
    val intervalSummary = intervalOptions.firstOrNull { it.first == backupInterval }?.second

    val listState = rememberLazyListState()
    val keyToIndex =
        remember {
            buildMap {
                put("pref_create_backup", 0)
                put("pref_restore_backup", 0)
                put("storage", 1)
                put(PreferenceKeys.baseStorageDirectory, 1)
                put("storage_disk_usage", 1)
                put("pref_storage_breakdown", 1)
                put("pref_reindex_downloads", 1)
                put("pref_offline_library", 1)
                put("pref_calibre_wireless_push", 1)
                put("storage_info", 2)
                put("automatic_backups", 3)
                put("backup_interval", 3)
                put("backup_directory", 3)
                put("backup_slots", 3)
                put("pref_export_library_csv", 3)
                put("cloud_sync", 4)
                put(PreferenceKeys.syncYomiHost, 4)
                put(PreferenceKeys.webDavUrl, 4)
                put(PreferenceKeys.koSyncServerUrl, 4)
                put(PreferenceKeys.googleDriveClientId, 4)
                put(PreferenceKeys.syncExcludeDevicePreferences, 4)
                put("pref_cloud_sync_now", 4)
                put("backup_info", 5)
            }
        }
    val highlightedKey = rememberScrollToKeyEffect(listState, keyToIndex)

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp,
            ),
    ) {
        item(key = "backup_primary_actions") {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onCreateBackupClick,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Backup,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.create_backup),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FilledTonalButton(
                    onClick = onRestoreBackupClick,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Restore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.restore_backup),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        item(key = "group_storage") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.storage),
                headerHighlighted = highlightedKey == "storage",
            ) {
                storageUsages.forEach { usage ->
                    item { shapes ->
                        StorageUsageCard(
                            usage = usage,
                            shape = shapes.shape,
                        )
                    }
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.storage_location),
                        summary = storageLocationSummary,
                        onClick = onStorageLocationClick,
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == PreferenceKeys.baseStorageDirectory,
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.storage_breakdown_title),
                        summary = stringResource(R.string.storage_breakdown_summary),
                        onClick = onStorageBreakdownClick,
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "pref_storage_breakdown",
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.storage_reindex_downloads),
                        summary = stringResource(R.string.storage_reindex_downloads_summary),
                        onClick = onReindexDownloadsClick,
                        shapes = shapes,
                        highlighted = highlightedKey == "pref_reindex_downloads",
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.storage_offline_library_title),
                        summary = stringResource(R.string.storage_offline_library_summary),
                        onClick = onOfflineLibraryClick,
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "pref_offline_library",
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.couch_calibre_wireless_title),
                        summary = stringResource(R.string.couch_calibre_wireless_summary),
                        onClick = { showCalibreDialog = true },
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "pref_calibre_wireless_push",
                    )
                }
            }
        }

        item(key = "storage_info") {
            InfoBannerCard(text = stringResource(R.string.storage_location_info))
        }

        item(key = "group_automatic_backups") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.automatic_backups),
                headerHighlighted = highlightedKey == "automatic_backups",
            ) {
                item { shapes ->
                    ListPreferenceRow(
                        title = stringResource(R.string.backup_frequency),
                        summary = intervalSummary,
                        valueBadge = intervalSummary,
                        onClick = { showIntervalDialog = true },
                        shapes = shapes,
                        highlighted = highlightedKey == "backup_interval",
                    )
                }
                if (backupInterval > 0) {
                    item { shapes ->
                        ClickPreferenceRow(
                            title = stringResource(R.string.backup_location),
                            summary = backupsDirectorySummary,
                            onClick = onBackupsDirectoryClick,
                            enabled = backupsDirectoryEnabled,
                            showChevron = backupsDirectoryEnabled,
                            shapes = shapes,
                            highlighted = highlightedKey == "backup_directory",
                        )
                    }
                    item { shapes ->
                        ListPreferenceRow(
                            title = stringResource(R.string.max_auto_backups),
                            summary = numberOfBackups.toString(),
                            valueBadge = numberOfBackups.toString(),
                            onClick = { showNumberOfBackupsDialog = true },
                            shapes = shapes,
                            highlighted = highlightedKey == "backup_slots",
                        )
                    }
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.export_library_csv),
                        summary = stringResource(R.string.export_library_csv_summary),
                        onClick = { showExportDialog = true },
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "pref_export_library_csv",
                    )
                }
            }
        }

        item(key = "group_cloud_sync") {
            Column(modifier = Modifier.fillMaxWidth()) {
                SegmentedPreferenceGroup(
                    title = stringResource(R.string.pref_category_sync),
                    headerHighlighted = highlightedKey == "cloud_sync",
                ) {
                    item { shapes ->
                        ClickPreferenceRow(
                            title = stringResource(R.string.pref_sync_syncyomi_v2),
                            summary =
                                if (cloudSyncState.isSyncYomiConfigured) {
                                    cloudSyncState.syncYomiHost
                                } else {
                                    "Not configured"
                                },
                            onClick = { showSyncYomiDialog = true },
                            showChevron = true,
                            shapes = shapes,
                            highlighted = highlightedKey == PreferenceKeys.syncYomiHost,
                        )
                    }
                    item { shapes ->
                        ClickPreferenceRow(
                            title = stringResource(R.string.pref_sync_webdav),
                            summary =
                                if (cloudSyncState.isWebDavConfigured) {
                                    "${cloudSyncState.webDavUrl} (${cloudSyncState.webDavRemotePath})"
                                } else {
                                    "Not configured"
                                },
                            onClick = { showWebDavDialog = true },
                            showChevron = true,
                            shapes = shapes,
                            highlighted = highlightedKey == PreferenceKeys.webDavUrl,
                        )
                    }
                    item { shapes ->
                        ClickPreferenceRow(
                            title = stringResource(R.string.pref_sync_kosync),
                            summary =
                                if (cloudSyncState.isKoSyncConfigured) {
                                    "${cloudSyncState.koSyncUsername} @ ${cloudSyncState.koSyncServerUrl}"
                                } else {
                                    "Not configured"
                                },
                            onClick = { showKoSyncDialog = true },
                            showChevron = true,
                            shapes = shapes,
                            highlighted = highlightedKey == PreferenceKeys.koSyncServerUrl,
                        )
                    }
                    item { shapes ->
                        ClickPreferenceRow(
                            title = stringResource(R.string.pref_sync_google_drive),
                            summary =
                                when {
                                    cloudSyncState.googleDriveConnected -> "Connected"
                                    cloudSyncState.googleDriveClientId.isNotBlank() -> "Client ID set (authorization required)"
                                    else -> "Not configured"
                                },
                            onClick = { showGoogleDriveDialog = true },
                            showChevron = true,
                            shapes = shapes,
                            highlighted = highlightedKey == PreferenceKeys.googleDriveClientId,
                        )
                    }
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.pref_sync_exclude_device_prefs),
                            summary = stringResource(R.string.pref_sync_exclude_device_prefs_summary),
                            checked = cloudSyncState.excludeDevicePreferences,
                            onCheckedChange = onExcludeDevicePreferencesChange,
                            shapes = shapes,
                            highlighted = highlightedKey == PreferenceKeys.syncExcludeDevicePreferences,
                        )
                    }
                }
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Button(
                        onClick = onSyncNowClick,
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Sync Now",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        item(key = "backup_info") {
            InfoBannerCard(
                text =
                    stringResource(R.string.backup_info) + "\n\n" +
                        stringResource(R.string.last_auto_backup_info, lastAutoBackupSummary),
            )
        }
    }

    if (showIntervalDialog) {
        SingleChoiceDialog(
            title = stringResource(R.string.backup_frequency),
            options = intervalOptions,
            selectedValue = backupInterval,
            onDismiss = { showIntervalDialog = false },
            onSelect = { value ->
                onBackupIntervalChange(value)
                showIntervalDialog = false
            },
        )
    }
    if (showNumberOfBackupsDialog) {
        SingleChoiceDialog(
            title = stringResource(R.string.max_auto_backups),
            options = numberOfBackupsOptions,
            selectedValue = numberOfBackups,
            onDismiss = { showNumberOfBackupsDialog = false },
            onSelect = { value ->
                onNumberOfBackupsChange(value)
                showNumberOfBackupsDialog = false
            },
        )
    }
    if (showExportDialog) {
        LibraryExportDialog(
            onConfirm = { options ->
                showExportDialog = false
                onExportLibraryConfirm(options)
            },
            onDismiss = { showExportDialog = false },
        )
    }
    if (showCalibreDialog) {
        CalibreWirelessDialog(onDismiss = { showCalibreDialog = false })
    }
    if (showSyncYomiDialog) {
        SyncYomiConfigDialog(
            initialHost = cloudSyncState.syncYomiHost,
            initialApiKey = cloudSyncState.syncYomiApiKey,
            onSave = { host, apiKey ->
                showSyncYomiDialog = false
                onSaveSyncYomi(host, apiKey)
            },
            onDismiss = { showSyncYomiDialog = false },
        )
    }
    if (showWebDavDialog) {
        WebDavConfigDialog(
            initialUrl = cloudSyncState.webDavUrl,
            initialUsername = cloudSyncState.webDavUsername,
            initialPassword = cloudSyncState.webDavPassword,
            initialRemotePath = cloudSyncState.webDavRemotePath,
            onSave = { url, username, password, remotePath ->
                showWebDavDialog = false
                onSaveWebDav(url, username, password, remotePath)
            },
            onDismiss = { showWebDavDialog = false },
        )
    }
    if (showKoSyncDialog) {
        KoSyncConfigDialog(
            initialServerUrl = cloudSyncState.koSyncServerUrl,
            initialUsername = cloudSyncState.koSyncUsername,
            hasExistingPassword = cloudSyncState.koSyncHasPassword,
            initialDeviceName = cloudSyncState.koSyncDeviceName,
            onSave = { serverUrl, username, password, deviceName ->
                showKoSyncDialog = false
                onSaveKoSync(serverUrl, username, password, deviceName)
            },
            onDismiss = { showKoSyncDialog = false },
        )
    }
    if (showGoogleDriveDialog) {
        GoogleDriveConfigDialog(
            initialClientId = cloudSyncState.googleDriveClientId,
            connected = cloudSyncState.googleDriveConnected,
            onLaunchAuth = onLaunchGoogleDriveAuth,
            onCompleteAuth = { clientId, redirectUri, authCode ->
                showGoogleDriveDialog = false
                onCompleteGoogleDriveAuth(clientId, redirectUri, authCode)
            },
            onDisconnect = {
                showGoogleDriveDialog = false
                onDisconnectGoogleDrive()
            },
            onDismiss = { showGoogleDriveDialog = false },
        )
    }
}

@Composable
private fun SyncYomiConfigDialog(
    initialHost: String,
    initialApiKey: String,
    onSave: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var host by remember(initialHost) { mutableStateOf(initialHost) }
    var apiKey by remember(initialApiKey) { mutableStateOf(initialApiKey) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.pref_sync_syncyomi_v2)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("Host URL") },
                    placeholder = { Text("https://sync.example.com") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API Key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(host, apiKey) }) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun WebDavConfigDialog(
    initialUrl: String,
    initialUsername: String,
    initialPassword: String,
    initialRemotePath: String,
    onSave: (String, String, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var url by remember(initialUrl) { mutableStateOf(initialUrl) }
    var username by remember(initialUsername) { mutableStateOf(initialUsername) }
    var password by remember(initialPassword) { mutableStateOf(initialPassword) }
    var remotePath by remember(initialRemotePath) { mutableStateOf(initialRemotePath) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.pref_sync_webdav)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("WebDAV URL") },
                    placeholder = { Text("https://dav.example.com/remote.php/dav/files/user") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = remotePath,
                    onValueChange = { remotePath = it },
                    label = { Text("Remote Path") },
                    placeholder = { Text(WebDavConfig.DEFAULT_REMOTE_FILENAME) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(url, username, password, remotePath) }) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun KoSyncConfigDialog(
    initialServerUrl: String,
    initialUsername: String,
    hasExistingPassword: Boolean,
    initialDeviceName: String,
    onSave: (String, String, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var serverUrl by remember(initialServerUrl) { mutableStateOf(initialServerUrl) }
    var username by remember(initialUsername) { mutableStateOf(initialUsername) }
    var password by remember { mutableStateOf("") }
    var deviceName by remember(initialDeviceName) { mutableStateOf(initialDeviceName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.pref_sync_kosync)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    label = { Text("Server URL") },
                    placeholder = { Text("https://sync.koreader.rocks") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    placeholder = {
                        Text(if (hasExistingPassword) "Leave blank to keep saved password" else "Password")
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = deviceName,
                    onValueChange = { deviceName = it },
                    label = { Text("Device Name") },
                    placeholder = { Text("AkaRead") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(serverUrl, username, password, deviceName) }) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun GoogleDriveConfigDialog(
    initialClientId: String,
    connected: Boolean,
    onLaunchAuth: (String, String) -> Unit,
    onCompleteAuth: (String, String, String) -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit,
) {
    var clientId by remember(initialClientId) { mutableStateOf(initialClientId) }
    var redirectUri by remember { mutableStateOf(CloudSyncCoordinator.DEFAULT_GOOGLE_DRIVE_REDIRECT_URI) }
    var authorizationCode by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.pref_sync_google_drive)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text =
                        if (connected) {
                            "Google Drive PKCE authorization is active. Re-authorize to refresh credentials or disconnect."
                        } else {
                            "Authorize with Google Drive using OAuth 2.0 PKCE. The browser redirects back automatically, or paste the returned code below."
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = clientId,
                    onValueChange = { clientId = it },
                    label = { Text("OAuth Client ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = redirectUri,
                    onValueChange = { redirectUri = it },
                    label = { Text("Redirect URI") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = { onLaunchAuth(clientId, redirectUri) },
                    enabled = clientId.isNotBlank() && redirectUri.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Authorize in Browser")
                }
                if (connected) {
                    OutlinedButton(
                        onClick = onDisconnect,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Disconnect")
                    }
                }
                OutlinedTextField(
                    value = authorizationCode,
                    onValueChange = { authorizationCode = it },
                    label = { Text("Authorization Code") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onCompleteAuth(clientId, redirectUri, authorizationCode) },
                enabled = clientId.isNotBlank() && authorizationCode.isNotBlank(),
            ) {
                Text("Complete")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun LibraryExportDialog(
    onConfirm: (LibraryExporter.ExportOptions) -> Unit,
    onDismiss: () -> Unit,
) {
    val defaultOptions = remember { LibraryExporter.ExportOptions() }
    val initialSelection =
        remember(defaultOptions) {
            buildSet {
                if (defaultOptions.includeTitle) add("title")
                if (defaultOptions.includeAuthor) add("author")
                if (defaultOptions.includeArtist) add("artist")
                if (defaultOptions.includeSource) add("source")
                if (defaultOptions.includeUrl) add("url")
            }
        }
    val columnOptions =
        listOf(
            "title" to stringResource(R.string.title),
            "author" to stringResource(R.string.author),
            "artist" to stringResource(R.string.artist),
            "source" to stringResource(R.string.source),
            "url" to stringResource(R.string.webview_url_label),
        )

    MultiChoiceDialog(
        title = stringResource(R.string.export_library_csv),
        options = columnOptions,
        selectedValues = initialSelection,
        confirmLabel = stringResource(R.string.export_library_confirm),
        confirmEnabled = { it.isNotEmpty() },
        onConfirm = { selected ->
            onConfirm(
                LibraryExporter.ExportOptions(
                    includeTitle = "title" in selected,
                    includeAuthor = "author" in selected,
                    includeArtist = "artist" in selected,
                    includeSource = "source" in selected,
                    includeUrl = "url" in selected,
                ),
            )
        },
        onDismiss = onDismiss,
    )
}
