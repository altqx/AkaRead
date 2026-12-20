package eu.kanade.tachiyomi.presentation.recents

import android.content.res.Configuration
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.presentation.manga.ChapterDownloadUiState
import eu.kanade.tachiyomi.util.compose.AppComposeTheme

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
    var headerMenuExpanded by remember { mutableStateOf(false) }
    val showHeaderMenu = onClearQueueClick != null || onForceBypassClick != null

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
                    .padding(start = 20.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = stringResource(R.string.download_queue),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (downloads.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier
                                .heightIn(min = 24.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = downloads.size.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }

            FilledTonalButton(
                onClick = if (isPaused) onResumeClick else onPauseClick,
                shape = RoundedCornerShape(20.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                colors =
                    ButtonDefaults.filledTonalButtonColors(
                        containerColor =
                            if (isPaused) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer
                            },
                        contentColor =
                            if (isPaused) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            },
                    ),
                modifier = Modifier.height(38.dp),
            ) {
                Icon(
                    imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(if (isPaused) R.string.resume else R.string.pause),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }

            if (showHeaderMenu) {
                Box {
                    FilledTonalIconButton(
                        onClick = { headerMenuExpanded = true },
                        shape = CircleShape,
                        colors =
                            IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.options),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = headerMenuExpanded,
                        onDismissRequest = { headerMenuExpanded = false },
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        if (onForceBypassClick != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.toggle_force_bypass_cloudflare)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Cloud,
                                        contentDescription = null,
                                        tint =
                                            if (forceBypassEnabled) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                    )
                                },
                                trailingIcon =
                                    if (forceBypassEnabled) {
                                        {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                onClick = {
                                    headerMenuExpanded = false
                                    onForceBypassClick()
                                },
                            )
                        }
                        if (onClearQueueClick != null) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.cancel_all),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteSweep,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                },
                                onClick = {
                                    headerMenuExpanded = false
                                    onClearQueueClick()
                                },
                            )
                        }
                    }
                }
            }
        }

        if (downloads.isEmpty()) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp, vertical = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(28.dp),
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = emptyText ?: stringResource(R.string.nothing_is_downloading),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 16.dp),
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
    val isError = download.status == ChapterDownloadUiState.Error
    val isDownloading = download.status == ChapterDownloadUiState.Downloading

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(16.dp))
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { menuExpanded = true },
                ),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // DownloadUiState does not expose a cover model yet; render a cover-proportioned status badge.
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(width = 42.dp, height = 58.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            when {
                                isError -> MaterialTheme.colorScheme.errorContainer
                                isDownloading -> MaterialTheme.colorScheme.primaryContainer
                                else -> MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                        ),
            ) {
                Icon(
                    imageVector =
                        when {
                            isError -> Icons.Rounded.ErrorOutline
                            isDownloading -> Icons.Rounded.Downloading
                            else -> Icons.Rounded.Schedule
                        },
                    contentDescription = null,
                    tint =
                        when {
                            isError -> MaterialTheme.colorScheme.onErrorContainer
                            isDownloading -> MaterialTheme.colorScheme.onPrimaryContainer
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    modifier = Modifier.size(22.dp),
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .padding(end = 4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = download.mangaTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (!download.progressText.isNullOrBlank()) {
                        Text(
                            text = download.progressText,
                            style = MaterialTheme.typography.labelSmall,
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
                if (isError) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = stringResource(R.string.download_error),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
                } else if (download.progress != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { download.progress.coerceIn(0f, 1f) },
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(CircleShape),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    )
                } else {
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(CircleShape),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    )
                }
            }

            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.options),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    shape = RoundedCornerShape(16.dp),
                ) {
                    if (onMoveToTop != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.move_to_top)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowUpward,
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onMoveToTop.invoke()
                            },
                        )
                    }
                    if (onMoveToBottom != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.move_to_bottom)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowDownward,
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onMoveToBottom.invoke()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.cancel),
                                color = MaterialTheme.colorScheme.error,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                        },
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

@Preview(name = "DownloadsSheetContent", showBackground = true)
@Composable
private fun DownloadsSheetContentPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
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
                        DownloadUiState(
                            id = 3,
                            mangaTitle = "Failed Series",
                            chapterTitle = "Chapter 8",
                            status = ChapterDownloadUiState.Error,
                        ),
                    ),
                onClearQueueClick = {},
            )
        }
    }
}

@Preview(name = "DownloadsSheetContent (Night)", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun DownloadsSheetContentNightPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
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
                isPaused = true,
                onClearQueueClick = {},
            )
        }
    }
}
