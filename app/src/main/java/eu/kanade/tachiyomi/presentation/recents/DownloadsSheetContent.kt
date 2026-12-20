package eu.kanade.tachiyomi.presentation.recents

import android.content.res.Configuration
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.presentation.manga.ChapterDownloadUiState
import eu.kanade.tachiyomi.util.compose.AppComposeTheme

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DownloadsSheetContent(
    downloads: List<DownloadUiState>,
    modifier: Modifier = Modifier,
    isPaused: Boolean = false,
    onPauseClick: () -> Unit = {},
    onResumeClick: () -> Unit = {},
    onCancelDownload: (DownloadUiState) -> Unit = {},
    onDownloadClick: (DownloadUiState) -> Unit = {},
    emptyText: String? = null,
    onClearQueueClick: (() -> Unit)? = null,
    onForceBypassClick: (() -> Unit)? = null,
    forceBypassEnabled: Boolean = false,
    onMoveToTop: ((DownloadUiState) -> Unit)? = null,
    onMoveToBottom: ((DownloadUiState) -> Unit)? = null,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.download_queue),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (onClearQueueClick != null) {
                TextButton(onClick = onClearQueueClick) {
                    Text(stringResource(R.string.cancel_all))
                }
            }
            if (onForceBypassClick != null) {
                IconButton(onClick = onForceBypassClick) {
                    Icon(
                        painter = painterResource(R.drawable.ic_cloud_24dp),
                        contentDescription = stringResource(R.string.toggle_force_bypass_cloudflare),
                        tint =
                            if (forceBypassEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                    )
                }
            }
            IconButton(
                onClick = if (isPaused) onResumeClick else onPauseClick,
            ) {
                Icon(
                    imageVector = if (isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                    contentDescription = stringResource(if (isPaused) R.string.resume else R.string.pause),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (downloads.isEmpty()) {
            if (emptyText != null) {
                Text(
                    text = emptyText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        } else {
            LazyColumn(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp),
            ) {
                items(downloads, key = { it.id }) { download ->
                    DownloadRow(
                        download = download,
                        onClick = { onDownloadClick(download) },
                        onCancelClick = { onCancelDownload(download) },
                        onMoveToTop = onMoveToTop?.let { handler -> { handler(download) } },
                        onMoveToBottom = onMoveToBottom?.let { handler -> { handler(download) } },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DownloadRow(
    download: DownloadUiState,
    onClick: () -> Unit,
    onCancelClick: () -> Unit,
    onMoveToTop: (() -> Unit)? = null,
    onMoveToBottom: (() -> Unit)? = null,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val showOverflow = onMoveToTop != null || onMoveToBottom != null
    Surface(
        color = Color.Transparent,
        modifier =
            Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { if (showOverflow) menuExpanded = true },
                ),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = download.mangaTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (!download.progressText.isNullOrBlank()) {
                        Text(
                            text = download.progressText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
                Text(
                    text = download.chapterTitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val isError = download.status == ChapterDownloadUiState.Error
                val progressColor =
                    if (isError) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                if (isError) {
                    Text(
                        text = stringResource(R.string.download_error),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    LinearProgressIndicator(
                        progress = { 1f },
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                        color = progressColor,
                        trackColor = MaterialTheme.colorScheme.errorContainer,
                    )
                } else if (download.progress != null) {
                    LinearProgressIndicator(
                        progress = { download.progress.coerceIn(0f, 1f) },
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                        color = progressColor,
                    )
                } else {
                    LinearProgressIndicator(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                        color = progressColor,
                    )
                }
            }
            IconButton(onClick = onCancelClick) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.cancel),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (showOverflow) {
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = stringResource(R.string.options),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        if (onMoveToTop != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.move_to_top)) },
                                onClick = {
                                    menuExpanded = false
                                    onMoveToTop.invoke()
                                },
                            )
                        }
                        if (onMoveToBottom != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.move_to_bottom)) },
                                onClick = {
                                    menuExpanded = false
                                    onMoveToBottom.invoke()
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.cancel)) },
                            onClick = {
                                menuExpanded = false
                                onCancelClick()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Preview(name = "DownloadsSheetContent", showBackground = true)
@Composable
private fun DownloadsSheetContentPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            DownloadsSheetContent(
                downloads =
                    listOf(
                        DownloadUiState(
                            id = 1,
                            mangaTitle = "Example Series",
                            chapterTitle = "Chapter 12",
                            progress = 0.4f,
                            progressText = "4/10",
                            status = ChapterDownloadUiState.Downloading,
                        ),
                        DownloadUiState(
                            id = 2,
                            mangaTitle = "Another Series",
                            chapterTitle = "Chapter 3",
                            status = ChapterDownloadUiState.Queued,
                        ),
                    ),
            )
        }
    }
}

@Preview(name = "DownloadsSheetContent (Night)", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun DownloadsSheetContentNightPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            DownloadsSheetContent(
                downloads =
                    listOf(
                        DownloadUiState(
                            id = 1,
                            mangaTitle = "Example Series",
                            chapterTitle = "Chapter 12",
                            progress = 0.4f,
                            progressText = "4/10",
                            status = ChapterDownloadUiState.Downloading,
                        ),
                        DownloadUiState(
                            id = 2,
                            mangaTitle = "Another Series",
                            chapterTitle = "Chapter 3",
                            status = ChapterDownloadUiState.Queued,
                        ),
                    ),
            )
        }
    }
}
