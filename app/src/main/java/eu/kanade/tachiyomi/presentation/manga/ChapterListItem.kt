package eu.kanade.tachiyomi.presentation.manga

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.util.compose.AppComposeTheme

@Composable
fun ChapterDownloadButton(
    state: ChapterDownloadUiState,
    modifier: Modifier = Modifier,
    progress: Float = 0f,
    onClick: (() -> Unit)? = null,
    accentColor: Color? = null,
    contentDescription: String? = null,
) {
    val accent = accentColor ?: MaterialTheme.colorScheme.primary
    val description =
        contentDescription
            ?: stringResource(
                when (state) {
                    ChapterDownloadUiState.Downloaded -> R.string.downloaded
                    ChapterDownloadUiState.Error,
                    ChapterDownloadUiState.Checked,
                    -> R.string.cancel
                    else -> R.string.download
                },
            )
    Box(
        modifier =
            modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(enabled = onClick != null) { onClick?.invoke() },
        contentAlignment = Alignment.Center,
    ) {
        when (state) {
            ChapterDownloadUiState.NotDownloaded -> {
                Box(
                    modifier =
                        Modifier
                            .size(28.dp)
                            .border(1.dp, accent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.ArrowDownward,
                        contentDescription = description,
                        tint = accent,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            ChapterDownloadUiState.Downloaded,
            ChapterDownloadUiState.Checked,
            -> {
                Box(
                    modifier =
                        Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = if (state == ChapterDownloadUiState.Downloaded) 0.75f else 1f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = description,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            ChapterDownloadUiState.Error -> {
                Box(
                    modifier =
                        Modifier
                            .size(28.dp)
                            .border(1.dp, MaterialTheme.colorScheme.error, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = description,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            ChapterDownloadUiState.Pending -> {
                Box(
                    modifier =
                        Modifier
                            .size(28.dp)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.HourglassEmpty,
                        contentDescription = description,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            ChapterDownloadUiState.Queued -> {
                CircularProgressIndicator(
                    modifier = Modifier.size(28.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Icon(
                    imageVector = Icons.Filled.ArrowDownward,
                    contentDescription = description,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
            ChapterDownloadUiState.Downloading -> {
                CircularProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier.size(28.dp),
                    strokeWidth = 2.dp,
                    color = accent,
                    trackColor = accent.copy(alpha = 0.25f),
                )
                Icon(
                    imageVector = Icons.Filled.ArrowDownward,
                    contentDescription = description,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ChapterListItem(
    chapter: ChapterUiState,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
    onDownloadClick: () -> Unit = {},
    onLongClick: () -> Unit = {},
    accentColor: Color? = null,
    missingGap: Boolean = chapter.missingGap,
    missingGapText: String? = chapter.missingGapText,
    onSwipeMarkRead: (() -> Unit)? = null,
    onSwipeBookmark: (() -> Unit)? = null,
) {
    val accent = accentColor ?: MaterialTheme.colorScheme.primary
    val subtitle =
        listOfNotNull(chapter.dateText, chapter.subtitleText)
            .filter { it.isNotBlank() }
            .joinToString(" • ")

    Column(modifier = modifier) {
        if (missingGap && missingGapText != null) {
            MissingChaptersItem(
                text = missingGapText,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (onSwipeMarkRead == null && onSwipeBookmark == null) {
            ChapterRowSurface(
                chapter = chapter,
                accent = accent,
                subtitle = subtitle,
                onClick = onClick,
                onDownloadClick = onDownloadClick,
                onLongClick = onLongClick,
            )
            return@Column
        }
        val dismissState =
            rememberSwipeToDismissBoxState(
                confirmValueChange = { value ->
                    when (value) {
                        SwipeToDismissBoxValue.StartToEnd -> {
                            onSwipeBookmark?.invoke()
                            false
                        }
                        SwipeToDismissBoxValue.EndToStart -> {
                            onSwipeMarkRead?.invoke()
                            false
                        }
                        SwipeToDismissBoxValue.Settled -> true
                    }
                },
            )
        SwipeToDismissBox(
            state = dismissState,
            enableDismissFromStartToEnd = onSwipeBookmark != null,
            enableDismissFromEndToStart = onSwipeMarkRead != null,
            backgroundContent = {
                when (dismissState.dismissDirection) {
                    SwipeToDismissBoxValue.StartToEnd -> {
                        Box(
                            modifier = Modifier.fillMaxSize().background(accent),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (chapter.bookmarked) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_bookmark_off_24dp),
                                    contentDescription = stringResource(R.string.bookmarked),
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(start = 21.dp).size(24.dp),
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Bookmark,
                                    contentDescription = stringResource(R.string.bookmarked),
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(start = 21.dp).size(24.dp),
                                )
                            }
                        }
                    }
                    SwipeToDismissBoxValue.EndToStart -> {
                        Box(
                            modifier = Modifier.fillMaxSize().background(colorResource(R.color.download)),
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_read_24dp),
                                contentDescription = stringResource(R.string.read),
                                tint = Color.White,
                                modifier = Modifier.padding(end = 21.dp).size(24.dp),
                            )
                        }
                    }
                    else -> Unit
                }
            },
        ) {
            ChapterRowSurface(
                chapter = chapter,
                accent = accent,
                subtitle = subtitle,
                onClick = onClick,
                onDownloadClick = onDownloadClick,
                onLongClick = onLongClick,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChapterRowSurface(
    chapter: ChapterUiState,
    accent: Color,
    subtitle: String,
    onClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color =
            if (chapter.selected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLowest
            },
        border =
            if (chapter.selected) {
                BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
            } else {
                null
            },
        modifier =
            Modifier
                .padding(horizontal = 8.dp, vertical = 2.dp)
                .fillMaxWidth()
                .combinedClickable(
                    enabled = chapter.enabled,
                    onClick = onClick,
                    onLongClick = onLongClick,
                ),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (chapter.bookmarked) {
                        Icon(
                            imageVector = Icons.Filled.Bookmark,
                            contentDescription = stringResource(R.string.bookmarked),
                            tint = accent,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Text(
                        text = chapter.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color =
                            when {
                                chapter.selected -> MaterialTheme.colorScheme.primary
                                chapter.read -> MaterialTheme.colorScheme.onSurfaceVariant
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (chapter.showDownloadButton) {
                ChapterDownloadButton(
                    state = chapter.downloadState,
                    progress = chapter.downloadProgress,
                    onClick = onDownloadClick,
                    accentColor = accent,
                )
            }
        }
    }
}

@Preview(name = "ChapterListItem", showBackground = true)
@Composable
private fun ChapterListItemPreview() {
    AppComposeTheme {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ChapterListItem(
                chapter =
                    ChapterUiState(
                        id = 1,
                        title = "Chapter 1 - The Real One",
                        dateText = "3 days ago",
                        subtitleText = "Scanlator",
                        bookmarked = true,
                        downloadState = ChapterDownloadUiState.Downloaded,
                        missingGap = true,
                        missingGapText = "Missing 2 chapters",
                    ),
            )
            ChapterListItem(
                chapter =
                    ChapterUiState(
                        id = 2,
                        title = "Chapter 2",
                        dateText = "2 days ago",
                        read = true,
                        downloadState = ChapterDownloadUiState.Downloading,
                        downloadProgress = 0.4f,
                    ),
            )
            ChapterListItem(
                chapter =
                    ChapterUiState(
                        id = 3,
                        title = "Chapter 3",
                        subtitleText = "On page 45 of 60",
                    ),
            )
        }
    }
}

@Preview(name = "ChapterListItem (Night)", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ChapterListItemNightPreview() {
    AppComposeTheme {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ChapterListItem(
                chapter =
                    ChapterUiState(
                        id = 1,
                        title = "Chapter 1 - The Real One",
                        dateText = "3 days ago",
                        subtitleText = "Scanlator",
                        bookmarked = true,
                        downloadState = ChapterDownloadUiState.Downloaded,
                        missingGap = true,
                        missingGapText = "Missing 2 chapters",
                    ),
            )
            ChapterListItem(
                chapter =
                    ChapterUiState(
                        id = 2,
                        title = "Chapter 2",
                        dateText = "2 days ago",
                        read = true,
                        downloadState = ChapterDownloadUiState.Downloading,
                        downloadProgress = 0.4f,
                    ),
            )
            ChapterListItem(
                chapter =
                    ChapterUiState(
                        id = 3,
                        title = "Chapter 3",
                        subtitleText = "On page 45 of 60",
                    ),
            )
        }
    }
}
