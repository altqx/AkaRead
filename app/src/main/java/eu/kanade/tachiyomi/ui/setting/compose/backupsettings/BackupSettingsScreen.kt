package eu.kanade.tachiyomi.ui.setting.compose.backupsettings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.export.LibraryExporter
import eu.kanade.tachiyomi.data.preference.PreferenceKeys
import eu.kanade.tachiyomi.presentation.core.components.HostWindowBlurEffect
import eu.kanade.tachiyomi.ui.main.compose.rememberBlurBarsEnabled
import eu.kanade.tachiyomi.ui.setting.compose.CategoryHeader
import eu.kanade.tachiyomi.ui.setting.compose.ClickPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.ListPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.SingleChoiceDialog
import eu.kanade.tachiyomi.ui.setting.compose.rememberScrollToKeyEffect
import eu.kanade.tachiyomi.util.storage.DiskUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun BackupSettingsScreen(
    storageLocationSummary: String,
    onStorageLocationClick: () -> Unit,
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

    val listState = rememberLazyListState()
    val hasStorageUsages = storageUsages.isNotEmpty()
    val keyToIndex =
        remember(backupInterval, hasStorageUsages) {
            buildMap {
                var index = 0
                put("storage", index++)
                put(PreferenceKeys.baseStorageDirectory, index++)
                if (hasStorageUsages) {
                    put("storage_disk_usage", index++)
                }
                put("storage_info", index++)
                put("pref_create_backup", index++)
                put("pref_restore_backup", index++)
                put("pref_export_library_csv", index++)
                put("automatic_backups", index++)
                put("backup_interval", index++)
                if (backupInterval > 0) {
                    put("backup_directory", index++)
                    put("backup_slots", index++)
                }
                put("backup_info", index++)
            }
        }
    val highlightedKey = rememberScrollToKeyEffect(listState, keyToIndex)
    val highlightedBackground = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = "storage") {
            CategoryHeader(
                modifier = if (highlightedKey == "storage") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.storage),
            )
        }
        item(key = PreferenceKeys.baseStorageDirectory) {
            ClickPreferenceRow(
                modifier =
                    if (highlightedKey == PreferenceKeys.baseStorageDirectory) {
                        Modifier.background(highlightedBackground)
                    } else {
                        Modifier
                    },
                title = stringResource(R.string.storage_location),
                summary = storageLocationSummary,
                onClick = onStorageLocationClick,
            )
        }
        if (hasStorageUsages) {
            item(key = "storage_disk_usage") {
                StorageInfo(usages = storageUsages)
            }
        }
        item(key = "storage_info") {
            BackupInfoRow(
                summary = stringResource(R.string.storage_location_info),
            )
        }
        item(key = "pref_create_backup") {
            ClickPreferenceRow(
                modifier = if (highlightedKey == "pref_create_backup") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.create_backup),
                summary = stringResource(R.string.can_be_used_to_restore),
                onClick = onCreateBackupClick,
            )
        }
        item(key = "pref_restore_backup") {
            ClickPreferenceRow(
                modifier = if (highlightedKey == "pref_restore_backup") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.restore_backup),
                summary = stringResource(R.string.restore_from_backup_file),
                onClick = onRestoreBackupClick,
            )
        }
        item(key = "pref_export_library_csv") {
            ClickPreferenceRow(
                modifier =
                    if (highlightedKey == "pref_export_library_csv") {
                        Modifier.background(highlightedBackground)
                    } else {
                        Modifier
                    },
                title = stringResource(R.string.export_library_csv),
                summary = stringResource(R.string.export_library_csv_summary),
                onClick = { showExportDialog = true },
            )
        }
        item(key = "automatic_backups") {
            CategoryHeader(
                modifier = if (highlightedKey == "automatic_backups") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.automatic_backups),
            )
        }
        item(key = "backup_interval") {
            ListPreferenceRow(
                modifier = if (highlightedKey == "backup_interval") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.backup_frequency),
                summary = intervalOptions.firstOrNull { it.first == backupInterval }?.second,
                onClick = { showIntervalDialog = true },
            )
        }
        if (backupInterval > 0) {
            item(key = "backup_directory") {
                ClickPreferenceRow(
                    modifier = if (highlightedKey == "backup_directory") Modifier.background(highlightedBackground) else Modifier,
                    title = stringResource(R.string.backup_location),
                    summary = backupsDirectorySummary,
                    onClick = onBackupsDirectoryClick,
                    enabled = backupsDirectoryEnabled,
                )
            }
            item(key = "backup_slots") {
                ListPreferenceRow(
                    modifier = if (highlightedKey == "backup_slots") Modifier.background(highlightedBackground) else Modifier,
                    title = stringResource(R.string.max_auto_backups),
                    summary = numberOfBackupsOptions.firstOrNull { it.first == numberOfBackups }?.second,
                    onClick = { showNumberOfBackupsDialog = true },
                )
            }
        }
        item(key = "backup_info") {
            BackupInfoRow(
                summary =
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
}

@Composable
private fun LibraryExportDialog(
    onConfirm: (LibraryExporter.ExportOptions) -> Unit,
    onDismiss: () -> Unit,
) {
    var options by remember { mutableStateOf(LibraryExporter.ExportOptions()) }

    HostWindowBlurEffect()
    val blurEnabled = rememberBlurBarsEnabled()
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor =
            if (blurEnabled) {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        title = {
            Text(
                text = stringResource(R.string.export_library_csv),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ExportOptionRow(
                    label = stringResource(R.string.title),
                    checked = options.includeTitle,
                    onToggle = { options = options.copy(includeTitle = !options.includeTitle) },
                )
                ExportOptionRow(
                    label = stringResource(R.string.author),
                    checked = options.includeAuthor,
                    onToggle = { options = options.copy(includeAuthor = !options.includeAuthor) },
                )
                ExportOptionRow(
                    label = stringResource(R.string.artist),
                    checked = options.includeArtist,
                    onToggle = { options = options.copy(includeArtist = !options.includeArtist) },
                )
                ExportOptionRow(
                    label = stringResource(R.string.source),
                    checked = options.includeSource,
                    onToggle = { options = options.copy(includeSource = !options.includeSource) },
                )
                ExportOptionRow(
                    label = stringResource(R.string.webview_url_label),
                    checked = options.includeUrl,
                    onToggle = { options = options.copy(includeUrl = !options.includeUrl) },
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(options) },
                enabled = options.hasSelectedColumn,
                shape = RoundedCornerShape(20.dp),
            ) {
                Text(stringResource(R.string.export_library_confirm))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(20.dp),
            ) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun ExportOptionRow(
    label: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    val rowShape = RoundedCornerShape(14.dp)
    Surface(
        shape = rowShape,
        color =
            if (checked) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                Color.Transparent
            },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(rowShape)
                    .clickable(role = Role.Checkbox, onClick = onToggle)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = checked,
                onCheckedChange = null,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                color =
                    if (checked) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun BackupInfoRow(summary: String) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_info_outline_24dp),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = summary,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}
