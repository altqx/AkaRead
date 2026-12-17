package eu.kanade.tachiyomi.ui.setting.compose.backupsettings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.setting.compose.CategoryHeader
import eu.kanade.tachiyomi.ui.setting.compose.ClickPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.ListPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.rememberScrollToKeyEffect

@Composable
fun BackupSettingsScreen(
    onCreateBackupClick: () -> Unit,
    onRestoreBackupClick: () -> Unit,
    backupInterval: Int,
    onBackupIntervalChange: (Int) -> Unit,
    backupsDirectorySummary: String,
    onBackupsDirectoryClick: () -> Unit,
    numberOfBackups: Int,
    onNumberOfBackupsChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    var showIntervalDialog by remember { mutableStateOf(false) }
    var showNumberOfBackupsDialog by remember { mutableStateOf(false) }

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
    val keyToIndex =
        remember(backupInterval) {
            buildMap {
                var index = 0
                put("pref_create_backup", index++)
                put("pref_restore_backup", index++)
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
            BackupInfoRow(summary = stringResource(R.string.backup_info))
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

@Composable
private fun SingleChoiceDialog(
    title: String,
    options: List<Pair<Int, String>>,
    selectedValue: Int,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { (value, label) ->
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(value) }
                                .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = value == selectedValue,
                            onClick = { onSelect(value) },
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}
