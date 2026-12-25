package app.akaread.ui.setting.compose.backupsettings

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.core.database.dao.SeriesStorageBreakdownRow
import app.akaread.data.download.DownloadManager
import app.akaread.di.fromAppGraph
import app.akaread.ui.setting.compose.ComposeSettingsController
import app.akaread.ui.setting.compose.InfoBannerCard
import app.akaread.ui.setting.compose.rememberSettingsSurfacePalette
import app.akaread.util.system.toast

class StorageBreakdownController : ComposeSettingsController() {
    override val settingsTitleRes: Int = R.string.storage_breakdown_title

    private val downloadManager: DownloadManager by fromAppGraph { it.downloadManager }

    @Composable
    override fun ComposeContent() {
        val rows by downloadManager.observeSeriesStorageBreakdown().collectAsState(initial = emptyList())
        val totalBytes by downloadManager.observeTotalDownloadBytes().collectAsState(initial = 0L)
        StorageBreakdownScreen(
            rows = rows,
            totalBytes = totalBytes,
            onReindexClick = {
                downloadManager.refreshCache()
                activity?.toast(R.string.storage_reindex_started)
            },
            onDeleteSeriesDownloads = { row ->
                downloadManager.deleteDownloadsByBreakdownRow(row)
            },
            contentPadding = contentPaddingValues(),
        )
    }

    override fun setupPreferenceScreen(screen: androidx.preference.PreferenceScreen) = screen
}

@Composable
fun StorageBreakdownScreen(
    rows: List<SeriesStorageBreakdownRow>,
    totalBytes: Long,
    onReindexClick: () -> Unit,
    onDeleteSeriesDownloads: (SeriesStorageBreakdownRow) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val context = LocalContext.current
    val palette = rememberSettingsSurfacePalette()
    var pendingDelete by remember { mutableStateOf<SeriesStorageBreakdownRow?>(null) }

    val formattedTotal = remember(totalBytes) { Formatter.formatFileSize(context, totalBytes.coerceAtLeast(0L)) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp,
                start = 16.dp,
                end = 16.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.storage_breakdown_total_downloads, formattedTotal),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                OutlinedButton(onClick = onReindexClick) {
                    Icon(imageVector = Icons.Rounded.Refresh, contentDescription = null)
                    Text(
                        text = stringResource(R.string.storage_reindex_downloads),
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
        }

        if (rows.isEmpty()) {
            item(key = "empty") {
                InfoBannerCard(text = stringResource(R.string.storage_breakdown_empty))
            }
        } else {
            items(rows, key = { "${it.sourceId}:${it.mangaDir}" }) { row ->
                val sizeLabel = remember(row.totalBytes) { Formatter.formatFileSize(context, row.totalBytes.coerceAtLeast(0L)) }
                val displayTitle = row.title?.takeIf { it.isNotBlank() } ?: row.mangaDir
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = palette.card,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = displayTitle,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(R.string.storage_breakdown_series_meta, row.chapterCount, sizeLabel),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (row.mangaId == null || row.favorite != true) {
                                AssistChip(
                                    onClick = {},
                                    label = { Text(stringResource(R.string.storage_breakdown_orphaned_badge)) },
                                )
                            }
                        }
                        IconButton(onClick = { pendingDelete = row }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.delete),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { row ->
        val sizeLabel = Formatter.formatFileSize(context, row.totalBytes.coerceAtLeast(0L))
        val displayTitle = row.title?.takeIf { it.isNotBlank() } ?: row.mangaDir
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.storage_breakdown_delete_confirm_title)) },
            text = { Text(stringResource(R.string.storage_breakdown_delete_confirm_body, displayTitle, sizeLabel)) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSeriesDownloads(row)
                        pendingDelete = null
                    },
                ) {
                    Text(stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}
