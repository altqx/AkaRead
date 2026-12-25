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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.data.export.LibraryExporter
import app.akaread.data.preference.PreferenceKeys
import app.akaread.presentation.core.components.HostWindowBlurEffect
import app.akaread.ui.main.compose.rememberBlurBarsEnabled
import app.akaread.ui.setting.compose.ClickPreferenceRow
import app.akaread.ui.setting.compose.InfoBannerCard
import app.akaread.ui.setting.compose.ListPreferenceRow
import app.akaread.ui.setting.compose.SegmentedPreferenceGroup
import app.akaread.ui.setting.compose.SingleChoiceDialog
import app.akaread.ui.setting.compose.rememberScrollToKeyEffect
import app.akaread.util.storage.DiskUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val context = LocalContext.current
    var showIntervalDialog by remember { mutableStateOf(false) }
    var showNumberOfBackupsDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showCalibreDialog by remember { mutableStateOf(false) }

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
                put("backup_info", 4)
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
}

@Composable
private fun LibraryExportDialog(
    onConfirm: (LibraryExporter.ExportOptions) -> Unit,
    onDismiss: () -> Unit,
) {
    var options by remember { mutableStateOf(LibraryExporter.ExportOptions()) }
    val rows =
        listOf(
            Triple(stringResource(R.string.title), options.includeTitle) {
                options = options.copy(includeTitle = !options.includeTitle)
            },
            Triple(stringResource(R.string.author), options.includeAuthor) {
                options = options.copy(includeAuthor = !options.includeAuthor)
            },
            Triple(stringResource(R.string.artist), options.includeArtist) {
                options = options.copy(includeArtist = !options.includeArtist)
            },
            Triple(stringResource(R.string.source), options.includeSource) {
                options = options.copy(includeSource = !options.includeSource)
            },
            Triple(stringResource(R.string.webview_url_label), options.includeUrl) {
                options = options.copy(includeUrl = !options.includeUrl)
            },
        )

    HostWindowBlurEffect()
    val blurEnabled = rememberBlurBarsEnabled()
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor =
            if (blurEnabled) {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        title = {
            Text(
                text = stringResource(R.string.export_library_csv),
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                rows.forEachIndexed { index, (label, checked, onToggle) ->
                    SegmentedListItem(
                        checked = checked,
                        onCheckedChange = { onToggle() },
                        shapes = ListItemDefaults.segmentedShapes(index, rows.size),
                        colors =
                            ListItemDefaults.segmentedColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ),
                        leadingContent = {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = null,
                                modifier = Modifier.clearAndSetSemantics {},
                            )
                        },
                        content = {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        },
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(options) },
                enabled = options.hasSelectedColumn,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.export_library_confirm))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}
