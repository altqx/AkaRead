package eu.kanade.tachiyomi.presentation.manga

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.presentation.core.components.ErrorScreen
import eu.kanade.tachiyomi.presentation.core.components.LoadingScreen

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MangaDetailsScreen(
    state: MangaDetailsUiState,
    modifier: Modifier = Modifier,
    onChapterClick: (ChapterUiState) -> Unit = {},
    onChapterDownloadClick: (ChapterUiState) -> Unit = {},
    onChapterLongClick: (ChapterUiState) -> Unit = {},
    onCoverClick: () -> Unit = {},
    onFavoriteClick: () -> Unit = {},
    onFavoriteLongClick: (() -> Unit)? = null,
    onTrackClick: () -> Unit = {},
    onShareClick: () -> Unit = {},
    onEditClick: () -> Unit = {},
    onWebViewClick: () -> Unit = {},
    onStartReadingClick: () -> Unit = {},
    onChapterFilterClick: () -> Unit = {},
    onToggleDescription: (() -> Unit)? = null,
    onTagClick: ((String) -> Unit)? = null,
    onRefresh: (() -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
    onChapterSwipeMarkRead: ((ChapterUiState) -> Unit)? = null,
    onChapterSwipeBookmark: ((ChapterUiState) -> Unit)? = null,
) {
    if (state.isLoading && state.chapters.isEmpty() && state.errorMessage == null && state.header.title.isBlank()) {
        LoadingScreen(modifier = modifier)
        return
    }
    if (state.errorMessage != null && state.chapters.isEmpty()) {
        ErrorScreen(
            message = state.errorMessage,
            onRetry = onRefresh,
            modifier = modifier,
        )
        return
    }

    Box(modifier = modifier) {
        if (onRefresh != null) {
            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                MangaDetailsList(
                    state = state,
                    listState = listState,
                    onChapterClick = onChapterClick,
                    onChapterDownloadClick = onChapterDownloadClick,
                    onChapterLongClick = onChapterLongClick,
                    onCoverClick = onCoverClick,
                    onFavoriteClick = onFavoriteClick,
                    onFavoriteLongClick = onFavoriteLongClick,
                    onTrackClick = onTrackClick,
                    onShareClick = onShareClick,
                    onEditClick = onEditClick,
                    onWebViewClick = onWebViewClick,
                    onStartReadingClick = onStartReadingClick,
                    onChapterFilterClick = onChapterFilterClick,
                    onToggleDescription = onToggleDescription,
                    onTagClick = onTagClick,
                    onChapterSwipeMarkRead = onChapterSwipeMarkRead,
                    onChapterSwipeBookmark = onChapterSwipeBookmark,
                )
            }
        } else {
            MangaDetailsList(
                state = state,
                listState = listState,
                onChapterClick = onChapterClick,
                onChapterDownloadClick = onChapterDownloadClick,
                onChapterLongClick = onChapterLongClick,
                onCoverClick = onCoverClick,
                onFavoriteClick = onFavoriteClick,
                onFavoriteLongClick = onFavoriteLongClick,
                onTrackClick = onTrackClick,
                onShareClick = onShareClick,
                onEditClick = onEditClick,
                onWebViewClick = onWebViewClick,
                onStartReadingClick = onStartReadingClick,
                onChapterFilterClick = onChapterFilterClick,
                onToggleDescription = onToggleDescription,
                onTagClick = onTagClick,
                onChapterSwipeMarkRead = onChapterSwipeMarkRead,
                onChapterSwipeBookmark = onChapterSwipeBookmark,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MangaDetailsList(
    state: MangaDetailsUiState,
    listState: LazyListState,
    onChapterClick: (ChapterUiState) -> Unit,
    onChapterDownloadClick: (ChapterUiState) -> Unit,
    onChapterLongClick: (ChapterUiState) -> Unit,
    onCoverClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onFavoriteLongClick: (() -> Unit)?,
    onTrackClick: () -> Unit,
    onShareClick: () -> Unit,
    onEditClick: () -> Unit,
    onWebViewClick: () -> Unit,
    onStartReadingClick: () -> Unit,
    onChapterFilterClick: () -> Unit,
    onToggleDescription: (() -> Unit)?,
    onTagClick: ((String) -> Unit)?,
    onChapterSwipeMarkRead: ((ChapterUiState) -> Unit)?,
    onChapterSwipeBookmark: ((ChapterUiState) -> Unit)?,
) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "manga-header") {
            MangaDetailsHeader(
                state = state.header,
                scrollOffsetPx = state.scrollOffsetPx,
                collapsedProgress = state.collapsedProgress,
                descriptionExpanded = state.descriptionExpanded,
                onCoverClick = onCoverClick,
                onToggleDescription = onToggleDescription,
                onTagClick = onTagClick,
            )
        }
        item(key = "manga-actions") {
            MangaDetailsActionRow(
                state = state,
                onFavoriteClick = onFavoriteClick,
                onFavoriteLongClick = onFavoriteLongClick,
                onTrackClick = onTrackClick,
                onShareClick = onShareClick,
                onEditClick = onEditClick,
                onWebViewClick = onWebViewClick,
            )
        }
        if (state.startReadingText != null) {
            item(key = "start-reading") {
                Button(
                    onClick = onStartReadingClick,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(text = state.startReadingText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        item(key = "chapters-header") {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, top = 12.dp, bottom = 8.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = state.chaptersTitleText ?: stringResource(R.string.chapters),
                    style = MaterialTheme.typography.titleSmall,
                    color =
                        MaterialTheme.colorScheme.onSurface.hueShiftedToAccent(state.header.accentColor),
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!state.filtersText.isNullOrBlank()) {
                    Text(
                        text = state.filtersText,
                        style = MaterialTheme.typography.bodySmall,
                        color =
                            MaterialTheme.colorScheme.onSurfaceVariant.hueShiftedToAccent(state.header.accentColor),
                        modifier =
                            Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Box(modifier = Modifier.weight(1f))
                }
                IconButton(onClick = onChapterFilterClick) {
                    Icon(
                        imageVector = Icons.Filled.FilterList,
                        contentDescription = stringResource(R.string.sort_and_filter),
                        tint = state.header.accentColor ?: MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        if (state.chapters.isEmpty() && !state.isLoading && state.emptyMessage != null) {
            item(key = "chapters-empty") {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = state.emptyMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        items(state.chapters, key = { it.id }) { chapter ->
            ChapterListItem(
                chapter = chapter,
                onClick = { onChapterClick(chapter) },
                onDownloadClick = { onChapterDownloadClick(chapter) },
                onLongClick = { onChapterLongClick(chapter) },
                accentColor = state.header.accentColor,
                onSwipeMarkRead = onChapterSwipeMarkRead?.let { handler -> { handler(chapter) } },
                onSwipeBookmark = onChapterSwipeBookmark?.let { handler -> { handler(chapter) } },
            )
        }
        if (state.isLoading) {
            item(key = "chapters-loading") {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MangaDetailsActionRow(
    state: MangaDetailsUiState,
    onFavoriteClick: () -> Unit,
    onFavoriteLongClick: (() -> Unit)?,
    onTrackClick: () -> Unit,
    onShareClick: () -> Unit,
    onEditClick: () -> Unit,
    onWebViewClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MangaActionPill(
            icon =
                when {
                    state.isLocked -> Icons.Filled.Lock
                    state.isFavorite -> Icons.Filled.Favorite
                    else -> Icons.Filled.FavoriteBorder
                },
            text =
                stringResource(
                    when {
                        state.isLocked -> R.string.unlock
                        state.isFavorite -> R.string.in_library
                        else -> R.string.add_to_library
                    },
                ),
            checked = state.isFavorite && !state.isLocked,
            onClick = onFavoriteClick,
            onLongClick = onFavoriteLongClick,
            modifier = Modifier.weight(1f),
        )
        if (state.showTrackButton) {
            MangaActionPill(
                icon = if (state.isTracked) Icons.Filled.Check else Icons.Filled.Sync,
                text = stringResource(if (state.isTracked) R.string.tracked else R.string.tracking),
                checked = state.isTracked,
                onClick = onTrackClick,
                modifier = Modifier.weight(1f),
            )
        }
        if (state.showWebViewButton) {
            MangaActionIconPill(
                icon = Icons.Filled.OpenInNew,
                contentDescription = stringResource(R.string.open_in_webview),
                onClick = onWebViewClick,
            )
        }
        if (state.showShareButton) {
            MangaActionIconPill(
                icon = Icons.Filled.Share,
                contentDescription = stringResource(R.string.share),
                onClick = onShareClick,
            )
        }
        if (state.showEditButton) {
            MangaActionIconPill(
                icon = Icons.Filled.Edit,
                contentDescription = stringResource(R.string.edit),
                onClick = onEditClick,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MangaActionPill(
    icon: ImageVector,
    text: String,
    checked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    Surface(
        shape = CircleShape,
        color =
            if (checked) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        contentColor =
            if (checked) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        modifier =
            modifier.combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
}

@Composable
private fun MangaActionIconPill(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.size(40.dp),
        onClick = onClick,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
