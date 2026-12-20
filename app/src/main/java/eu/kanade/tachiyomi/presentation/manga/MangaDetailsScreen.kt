package eu.kanade.tachiyomi.presentation.manga

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.presentation.core.components.ErrorScreen
import eu.kanade.tachiyomi.presentation.core.components.LoadingScreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MangaDetailsScreen(
    state: MangaDetailsUiState,
    modifier: Modifier = Modifier,
    topPadding: Dp = 0.dp,
    bottomPadding: Dp = 0.dp,
    isTablet: Boolean = false,
    hingeGap: Dp = 0.dp,
    backgroundColor: Color? = null,
    onChapterClick: (ChapterUiState) -> Unit = {},
    onChapterDownloadClick: (ChapterUiState) -> Unit = {},
    onChapterDownloadMenuAction: ((ChapterUiState, ChapterDownloadMenuAction) -> Unit)? = null,
    onChapterLongClick: (ChapterUiState) -> Unit = {},
    onCoverClick: () -> Unit = {},
    onCoverMenuAction: ((CoverMenuAction) -> Unit)? = null,
    onTextMenuAction: ((String, TextMenuAction) -> Unit)? = null,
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
    onTagAction: ((String, TagMenuAction) -> Unit)? = null,
    onRefresh: (() -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
    onChapterSwipeMarkRead: ((ChapterUiState) -> Unit)? = null,
    onChapterSwipeBookmark: ((ChapterUiState) -> Unit)? = null,
) {
    val screenBg = backgroundColor ?: MaterialTheme.colorScheme.background

    if (state.isLoading && state.chapters.isEmpty() && state.errorMessage == null && state.header.title.isBlank()) {
        LoadingScreen(modifier = modifier.background(screenBg))
        return
    }
    if (state.errorMessage != null && state.chapters.isEmpty()) {
        ErrorScreen(
            message = state.errorMessage,
            onRetry = onRefresh,
            modifier = modifier.background(screenBg),
        )
        return
    }

    val fabVisible = state.startReadingText != null
    val fabClearance = if (fabVisible) 88.dp else 16.dp
    val fabExpanded = rememberScrollDirectionExpanded(listState)
    val pullState = rememberPullToRefreshState()

    Box(modifier = modifier.background(screenBg)) {
        MangaDetailsBackdrop(
            model = state.header.backdropModel,
            height = topPadding + 280.dp,
            scrollOffsetPx = if (isTablet) 0f else state.scrollOffsetPx,
            backgroundColor = screenBg,
        )

        val content: @Composable () -> Unit = {
            if (isTablet) {
                Row(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier =
                            Modifier
                                .weight(0.45f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState())
                                .padding(bottom = bottomPadding + 16.dp),
                    ) {
                        MangaDetailsHeader(
                            state = state.header,
                            scrollOffsetPx = 0f,
                            collapsedProgress = 0f,
                            descriptionExpanded = state.descriptionExpanded,
                            topPadding = topPadding + 12.dp,
                            showBackdrop = false,
                            backgroundColor = screenBg,
                            coverMenuConfig = state.coverMenuConfig,
                            textMenuConfig = state.textMenuConfig,
                            tagMenuConfig = state.tagMenuConfig,
                            onCoverClick = onCoverClick,
                            onCoverMenuAction = onCoverMenuAction,
                            onTextMenuAction = onTextMenuAction,
                            onToggleDescription = onToggleDescription,
                            onTagClick = onTagClick,
                            onTagAction = onTagAction,
                        )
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
                    if (hingeGap > 0.dp) {
                        Spacer(modifier = Modifier.width(hingeGap))
                    }
                    ChaptersLazyList(
                        state = state,
                        listState = listState,
                        contentPadding = PaddingValues(top = topPadding + 4.dp, bottom = bottomPadding + fabClearance),
                        modifier = Modifier.weight(0.55f).fillMaxHeight(),
                        onChapterClick = onChapterClick,
                        onChapterDownloadClick = onChapterDownloadClick,
                        onChapterDownloadMenuAction = onChapterDownloadMenuAction,
                        onChapterLongClick = onChapterLongClick,
                        onChapterFilterClick = onChapterFilterClick,
                        onChapterSwipeMarkRead = onChapterSwipeMarkRead,
                        onChapterSwipeBookmark = onChapterSwipeBookmark,
                    )
                }
            } else {
                MangaDetailsPhoneList(
                    state = state,
                    listState = listState,
                    topPadding = topPadding,
                    bottomPadding = bottomPadding + fabClearance,
                    screenBg = screenBg,
                    onChapterClick = onChapterClick,
                    onChapterDownloadClick = onChapterDownloadClick,
                    onChapterDownloadMenuAction = onChapterDownloadMenuAction,
                    onChapterLongClick = onChapterLongClick,
                    onCoverClick = onCoverClick,
                    onCoverMenuAction = onCoverMenuAction,
                    onTextMenuAction = onTextMenuAction,
                    onFavoriteClick = onFavoriteClick,
                    onFavoriteLongClick = onFavoriteLongClick,
                    onTrackClick = onTrackClick,
                    onShareClick = onShareClick,
                    onEditClick = onEditClick,
                    onWebViewClick = onWebViewClick,
                    onChapterFilterClick = onChapterFilterClick,
                    onToggleDescription = onToggleDescription,
                    onTagClick = onTagClick,
                    onTagAction = onTagAction,
                    onChapterSwipeMarkRead = onChapterSwipeMarkRead,
                    onChapterSwipeBookmark = onChapterSwipeBookmark,
                )
            }
        }

        if (onRefresh != null) {
            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = onRefresh,
                state = pullState,
                modifier = Modifier.fillMaxSize(),
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = pullState,
                        isRefreshing = state.isRefreshing,
                        modifier =
                            Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = topPadding),
                    )
                },
            ) {
                content()
            }
        } else {
            content()
        }

        if (fabVisible) {
            val fabContainer = state.header.accentColor ?: MaterialTheme.colorScheme.primary
            val fabContent = fabContainer.contentColorForBackground()
            ExtendedFloatingActionButton(
                onClick = onStartReadingClick,
                expanded = fabExpanded,
                containerColor = fabContainer,
                contentColor = fabContent,
                icon = {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                    )
                },
                text = {
                    Text(
                        text = state.startReadingText.orEmpty(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                modifier =
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = bottomPadding + 16.dp),
            )
        }
    }
}

@Composable
private fun rememberScrollDirectionExpanded(listState: LazyListState): Boolean {
    var expanded by remember { mutableStateOf(true) }
    var previousIndex by remember { mutableIntStateOf(listState.firstVisibleItemIndex) }
    var previousOffset by remember { mutableIntStateOf(listState.firstVisibleItemScrollOffset) }

    LaunchedEffect(listState) {
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
            if (index == 0 && offset <= 24) {
                expanded = true
            } else if (index != previousIndex) {
                expanded = index < previousIndex
            } else if (offset != previousOffset) {
                expanded = offset < previousOffset
            }
            previousIndex = index
            previousOffset = offset
        }
    }
    return expanded
}

@Composable
private fun MangaDetailsPhoneList(
    state: MangaDetailsUiState,
    listState: LazyListState,
    topPadding: Dp,
    bottomPadding: Dp,
    screenBg: Color,
    onChapterClick: (ChapterUiState) -> Unit,
    onChapterDownloadClick: (ChapterUiState) -> Unit,
    onChapterDownloadMenuAction: ((ChapterUiState, ChapterDownloadMenuAction) -> Unit)?,
    onChapterLongClick: (ChapterUiState) -> Unit,
    onCoverClick: () -> Unit,
    onCoverMenuAction: ((CoverMenuAction) -> Unit)?,
    onTextMenuAction: ((String, TextMenuAction) -> Unit)?,
    onFavoriteClick: () -> Unit,
    onFavoriteLongClick: (() -> Unit)?,
    onTrackClick: () -> Unit,
    onShareClick: () -> Unit,
    onEditClick: () -> Unit,
    onWebViewClick: () -> Unit,
    onChapterFilterClick: () -> Unit,
    onToggleDescription: (() -> Unit)?,
    onTagClick: ((String) -> Unit)?,
    onTagAction: ((String, TagMenuAction) -> Unit)?,
    onChapterSwipeMarkRead: ((ChapterUiState) -> Unit)?,
    onChapterSwipeBookmark: ((ChapterUiState) -> Unit)?,
) {
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(bottom = bottomPadding),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "manga-header") {
            MangaDetailsHeader(
                state = state.header,
                scrollOffsetPx = state.scrollOffsetPx,
                collapsedProgress = state.collapsedProgress,
                descriptionExpanded = state.descriptionExpanded,
                topPadding = topPadding + 8.dp,
                showBackdrop = false,
                backgroundColor = screenBg,
                coverMenuConfig = state.coverMenuConfig,
                textMenuConfig = state.textMenuConfig,
                tagMenuConfig = state.tagMenuConfig,
                onCoverClick = onCoverClick,
                onCoverMenuAction = onCoverMenuAction,
                onTextMenuAction = onTextMenuAction,
                onToggleDescription = onToggleDescription,
                onTagClick = onTagClick,
                onTagAction = onTagAction,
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
        item(key = "chapters-header") {
            ChaptersSectionHeader(
                state = state,
                onChapterFilterClick = onChapterFilterClick,
            )
        }
        if (state.chapters.isEmpty() && !state.isLoading && state.emptyMessage != null) {
            item(key = "chapters-empty") {
                EmptyChaptersMessage(message = state.emptyMessage)
            }
        }
        items(state.chapters, key = { it.id }) { chapter ->
            ChapterListItem(
                chapter = chapter,
                onClick = { onChapterClick(chapter) },
                onDownloadClick = { onChapterDownloadClick(chapter) },
                onDownloadMenuAction =
                    onChapterDownloadMenuAction?.let { handler ->
                        { action -> handler(chapter, action) }
                    },
                onLongClick = { onChapterLongClick(chapter) },
                accentColor = state.header.accentColor,
                onSwipeMarkRead = onChapterSwipeMarkRead?.let { handler -> { handler(chapter) } },
                onSwipeBookmark = onChapterSwipeBookmark?.let { handler -> { handler(chapter) } },
            )
        }
        if (state.isLoading) {
            item(key = "chapters-loading") {
                ChaptersLoadingFooter()
            }
        }
    }
}

@Composable
private fun ChaptersLazyList(
    state: MangaDetailsUiState,
    listState: LazyListState,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    onChapterClick: (ChapterUiState) -> Unit,
    onChapterDownloadClick: (ChapterUiState) -> Unit,
    onChapterDownloadMenuAction: ((ChapterUiState, ChapterDownloadMenuAction) -> Unit)?,
    onChapterLongClick: (ChapterUiState) -> Unit,
    onChapterFilterClick: () -> Unit,
    onChapterSwipeMarkRead: ((ChapterUiState) -> Unit)?,
    onChapterSwipeBookmark: ((ChapterUiState) -> Unit)?,
) {
    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        modifier = modifier,
    ) {
        item(key = "chapters-header") {
            ChaptersSectionHeader(
                state = state,
                onChapterFilterClick = onChapterFilterClick,
            )
        }
        if (state.chapters.isEmpty() && !state.isLoading && state.emptyMessage != null) {
            item(key = "chapters-empty") {
                EmptyChaptersMessage(message = state.emptyMessage)
            }
        }
        items(state.chapters, key = { it.id }) { chapter ->
            ChapterListItem(
                chapter = chapter,
                onClick = { onChapterClick(chapter) },
                onDownloadClick = { onChapterDownloadClick(chapter) },
                onDownloadMenuAction =
                    onChapterDownloadMenuAction?.let { handler ->
                        { action -> handler(chapter, action) }
                    },
                onLongClick = { onChapterLongClick(chapter) },
                accentColor = state.header.accentColor,
                onSwipeMarkRead = onChapterSwipeMarkRead?.let { handler -> { handler(chapter) } },
                onSwipeBookmark = onChapterSwipeBookmark?.let { handler -> { handler(chapter) } },
            )
        }
        if (state.isLoading) {
            item(key = "chapters-loading") {
                ChaptersLoadingFooter()
            }
        }
    }
}

@Composable
private fun ChaptersSectionHeader(
    state: MangaDetailsUiState,
    onChapterFilterClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 8.dp, bottom = 6.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = state.chaptersTitleText ?: stringResource(R.string.chapters),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface.hueShiftedToAccent(state.header.accentColor),
            modifier = Modifier.weight(1f, fill = false),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!state.filtersText.isNullOrBlank()) {
            Text(
                text = state.filtersText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.hueShiftedToAccent(state.header.accentColor),
                modifier =
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Spacer(modifier = Modifier.weight(1f))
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

@Composable
private fun EmptyChaptersMessage(message: String) {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ChaptersLoadingFooter() {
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
    val activeColor = state.header.accentColor ?: MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.Top,
    ) {
        MangaActionButton(
            icon =
                when {
                    state.isLocked -> Icons.Filled.Lock
                    state.isFavorite -> Icons.Filled.Favorite
                    else -> Icons.Filled.FavoriteBorder
                },
            label =
                stringResource(
                    when {
                        state.isLocked -> R.string.unlock
                        state.isFavorite -> R.string.in_library
                        else -> R.string.add_to_library
                    },
                ),
            active = state.isFavorite && !state.isLocked,
            activeColor = activeColor,
            inactiveColor = inactiveColor,
            onClick = onFavoriteClick,
            onLongClick = onFavoriteLongClick,
            modifier = Modifier.weight(1f),
        )
        if (state.showTrackButton) {
            MangaActionButton(
                icon = if (state.isTracked) Icons.Filled.Check else Icons.Filled.Sync,
                label = stringResource(if (state.isTracked) R.string.tracked else R.string.tracking),
                active = state.isTracked,
                activeColor = activeColor,
                inactiveColor = inactiveColor,
                onClick = onTrackClick,
                modifier = Modifier.weight(1f),
            )
        }
        if (state.showWebViewButton) {
            MangaActionButton(
                icon = Icons.Filled.OpenInNew,
                label = stringResource(R.string.open_in_webview),
                active = false,
                activeColor = activeColor,
                inactiveColor = inactiveColor,
                onClick = onWebViewClick,
                modifier = Modifier.weight(1f),
            )
        }
        if (state.showShareButton) {
            MangaActionButton(
                icon = Icons.Filled.Share,
                label = stringResource(R.string.share),
                active = false,
                activeColor = activeColor,
                inactiveColor = inactiveColor,
                onClick = onShareClick,
                modifier = Modifier.weight(1f),
            )
        }
        if (state.showEditButton) {
            MangaActionButton(
                icon = Icons.Filled.Edit,
                label = stringResource(R.string.edit),
                active = false,
                activeColor = activeColor,
                inactiveColor = inactiveColor,
                onClick = onEditClick,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MangaActionButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    activeColor: Color,
    inactiveColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val haptic = LocalHapticFeedback.current
    val tint = if (active) activeColor else inactiveColor
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            modifier
                .clip(RoundedCornerShape(12.dp))
                .combinedClickable(
                    onClick = onClick,
                    onLongClick =
                        if (onLongClick != null) {
                            {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLongClick()
                            }
                        } else {
                            null
                        },
                ).padding(horizontal = 4.dp, vertical = 8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 2,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
