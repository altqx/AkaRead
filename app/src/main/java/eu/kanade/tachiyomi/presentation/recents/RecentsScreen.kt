package eu.kanade.tachiyomi.presentation.recents

import android.content.res.Configuration
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import eu.kanade.tachiyomi.presentation.core.components.EmptyScreen
import eu.kanade.tachiyomi.presentation.core.components.ErrorScreen
import eu.kanade.tachiyomi.presentation.core.components.LoadingScreen
import eu.kanade.tachiyomi.presentation.core.components.MangaCover
import eu.kanade.tachiyomi.presentation.manga.ChapterDownloadButton
import eu.kanade.tachiyomi.presentation.manga.ChapterDownloadUiState
import eu.kanade.tachiyomi.util.compose.AppComposeTheme

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun RecentsScreen(
    state: RecentsUiState,
    modifier: Modifier = Modifier,
    onItemClick: (RecentChapterUiState) -> Unit = {},
    onItemLongClick: (RecentChapterUiState) -> Unit = {},
    onCoverClick: ((RecentChapterUiState) -> Unit)? = null,
    onDownloadClick: (RecentChapterUiState) -> Unit = {},
    onRemoveHistoryClick: (RecentChapterUiState) -> Unit = {},
    onToggleExtraChapters: (RecentChapterUiState) -> Unit = {},
    onSubChapterClick: (RecentChapterUiState) -> Unit = { onItemClick(it) },
    onSubChapterLongClick: (RecentChapterUiState) -> Unit = { onItemLongClick(it) },
    onSectionFooterClick: (RecentsSectionUiState) -> Unit = {},
    onTabSelected: (RecentsViewTab) -> Unit = {},
    onRefresh: (() -> Unit)? = null,
    onDismissDownloadsSheet: () -> Unit = {},
    onPauseDownloads: () -> Unit = {},
    onResumeDownloads: () -> Unit = {},
    onCancelDownload: (DownloadUiState) -> Unit = {},
    showTabs: Boolean = false,
    listState: LazyListState = rememberLazyListState(),
    onSwipeMarkRead: ((RecentChapterUiState) -> Unit)? = null,
    onClearQueueClick: (() -> Unit)? = null,
    onForceBypassClick: (() -> Unit)? = null,
    forceBypassEnabled: Boolean = false,
    onMoveDownloadToTop: ((DownloadUiState) -> Unit)? = null,
    onMoveDownloadToBottom: ((DownloadUiState) -> Unit)? = null,
) {
    Column(modifier = modifier) {
        if (showTabs) {
            PrimaryTabRow(selectedTabIndex = state.viewType.ordinal) {
                RecentsViewTab.entries.forEach { tab ->
                    Tab(
                        selected = state.viewType == tab,
                        onClick = { onTabSelected(tab) },
                        text = { Text(text = stringResource(tab.labelRes)) },
                    )
                }
            }
        }
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
        ) {
            when {
                state.isLoading && state.sections.isEmpty() && state.items.isEmpty() && state.errorMessage == null -> {
                    LoadingScreen()
                }
                state.errorMessage != null && state.sections.isEmpty() && state.items.isEmpty() -> {
                    ErrorScreen(
                        message = state.errorMessage,
                        onRetry = onRefresh,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                state.sections.isEmpty() && state.items.isEmpty() -> {
                    EmptyScreen(
                        title =
                            state.emptyMessage
                                ?: stringResource(
                                    when (state.viewType) {
                                        RecentsViewTab.Updates -> R.string.no_recent_chapters
                                        RecentsViewTab.History -> R.string.no_recently_read_manga
                                        else -> R.string.no_recent_read_updated_manga
                                    },
                                ),
                        icon =
                            if (state.viewType.isHistory) {
                                Icons.Filled.History
                            } else {
                                Icons.Filled.Search
                            },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                onRefresh != null -> {
                    PullToRefreshBox(
                        isRefreshing = state.isRefreshing,
                        onRefresh = onRefresh,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        RecentsList(
                            state = state,
                            listState = listState,
                            onItemClick = onItemClick,
                            onItemLongClick = onItemLongClick,
                            onCoverClick = onCoverClick,
                            onDownloadClick = onDownloadClick,
                            onRemoveHistoryClick = onRemoveHistoryClick,
                            onToggleExtraChapters = onToggleExtraChapters,
                            onSubChapterClick = onSubChapterClick,
                            onSubChapterLongClick = onSubChapterLongClick,
                            onSectionFooterClick = onSectionFooterClick,
                            onSwipeMarkRead = onSwipeMarkRead,
                        )
                    }
                }
                else -> {
                    RecentsList(
                        state = state,
                        listState = listState,
                        onItemClick = onItemClick,
                        onItemLongClick = onItemLongClick,
                        onCoverClick = onCoverClick,
                        onDownloadClick = onDownloadClick,
                        onRemoveHistoryClick = onRemoveHistoryClick,
                        onToggleExtraChapters = onToggleExtraChapters,
                        onSubChapterClick = onSubChapterClick,
                        onSubChapterLongClick = onSubChapterLongClick,
                        onSectionFooterClick = onSectionFooterClick,
                        onSwipeMarkRead = onSwipeMarkRead,
                    )
                }
            }
        }
    }

    if (state.downloadsSheetVisible) {
        ModalBottomSheet(onDismissRequest = onDismissDownloadsSheet) {
            DownloadsSheetContent(
                downloads = state.downloads,
                isPaused = state.downloadsPaused,
                onPauseClick = onPauseDownloads,
                onResumeClick = onResumeDownloads,
                onCancelDownload = onCancelDownload,
                onClearQueueClick = onClearQueueClick,
                onForceBypassClick = onForceBypassClick,
                forceBypassEnabled = forceBypassEnabled,
                onMoveToTop = onMoveDownloadToTop,
                onMoveToBottom = onMoveDownloadToBottom,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentsList(
    state: RecentsUiState,
    listState: LazyListState,
    onItemClick: (RecentChapterUiState) -> Unit,
    onItemLongClick: (RecentChapterUiState) -> Unit,
    onCoverClick: ((RecentChapterUiState) -> Unit)?,
    onDownloadClick: (RecentChapterUiState) -> Unit,
    onRemoveHistoryClick: (RecentChapterUiState) -> Unit,
    onToggleExtraChapters: (RecentChapterUiState) -> Unit,
    onSubChapterClick: (RecentChapterUiState) -> Unit,
    onSubChapterLongClick: (RecentChapterUiState) -> Unit,
    onSectionFooterClick: (RecentsSectionUiState) -> Unit,
    onSwipeMarkRead: ((RecentChapterUiState) -> Unit)?,
) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
    ) {
        if (state.sections.isNotEmpty()) {
            state.sections.forEachIndexed { sectionIndex, section ->
                val showHeader =
                    section.headerText != null ||
                        (sectionIndex == 0 && state.lastUpdatedText != null)
                if (showHeader) {
                    item(key = "section-${section.id}") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (sectionIndex == 0 && state.lastUpdatedText != null) {
                                Text(
                                    text = state.lastUpdatedText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 12.dp, top = 18.dp),
                                )
                            }
                            if (section.headerText != null) {
                                Text(
                                    text = section.headerText,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier =
                                        Modifier.padding(
                                            start = 12.dp,
                                            top = if (sectionIndex == 0 && state.lastUpdatedText != null) 8.dp else 18.dp,
                                            bottom = 6.dp,
                                        ),
                                )
                            }
                        }
                    }
                }
                items(section.items, key = { "${section.id}-${it.key}" }) { item ->
                    RecentChapterRow(
                        item = item,
                        onClick = { onItemClick(item) },
                        onLongClick = { onItemLongClick(item) },
                        onCoverClick = onCoverClick?.let { handler -> { handler(item) } },
                        onDownloadClick = { onDownloadClick(item) },
                        onRemoveHistoryClick = { onRemoveHistoryClick(item) },
                        onToggleExtraChapters = { onToggleExtraChapters(item) },
                        onSubChapterClick = onSubChapterClick,
                        onSubChapterLongClick = onSubChapterLongClick,
                        onSubDownloadClick = onDownloadClick,
                        onSwipeMarkRead = onSwipeMarkRead?.let { handler -> { handler(item) } },
                    )
                }
                if (section.footerText != null) {
                    item(key = "footer-${section.id}") {
                        RecentsSectionFooter(
                            text = section.footerText,
                            onClick = { onSectionFooterClick(section) },
                        )
                    }
                }
            }
        } else {
            items(state.items, key = { it.key }) { item ->
                RecentChapterRow(
                    item = item,
                    onClick = { onItemClick(item) },
                    onLongClick = { onItemLongClick(item) },
                    onCoverClick = onCoverClick?.let { handler -> { handler(item) } },
                    onDownloadClick = { onDownloadClick(item) },
                    onRemoveHistoryClick = { onRemoveHistoryClick(item) },
                    onToggleExtraChapters = { onToggleExtraChapters(item) },
                    onSubChapterClick = onSubChapterClick,
                    onSubChapterLongClick = onSubChapterLongClick,
                    onSubDownloadClick = onDownloadClick,
                    onSwipeMarkRead = onSwipeMarkRead?.let { handler -> { handler(item) } },
                )
            }
        }
        if (state.isLoading) {
            item(key = "recents-loading") {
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

@Composable
private fun RecentsSectionFooter(
    text: String,
    onClick: () -> Unit,
) {
    Surface(
        color = Color.Transparent,
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable { onClick() },
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.ArrowForward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun RecentChapterRow(
    item: RecentChapterUiState,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
    onLongClick: () -> Unit = {},
    onCoverClick: (() -> Unit)? = null,
    onDownloadClick: () -> Unit = {},
    onRemoveHistoryClick: () -> Unit = {},
    onToggleExtraChapters: () -> Unit = {},
    onSubChapterClick: (RecentChapterUiState) -> Unit = {},
    onSubChapterLongClick: (RecentChapterUiState) -> Unit = {},
    onSubDownloadClick: (RecentChapterUiState) -> Unit = {},
    onSwipeMarkRead: (() -> Unit)? = null,
) {
    if (onSwipeMarkRead == null) {
        RecentChapterRowSurface(
            item = item,
            modifier = modifier,
            onClick = onClick,
            onLongClick = onLongClick,
            onCoverClick = onCoverClick,
            onDownloadClick = onDownloadClick,
            onRemoveHistoryClick = onRemoveHistoryClick,
            onToggleExtraChapters = onToggleExtraChapters,
            onSubChapterClick = onSubChapterClick,
            onSubChapterLongClick = onSubChapterLongClick,
            onSubDownloadClick = onSubDownloadClick,
        )
        return
    }
    val dismissState =
        rememberSwipeToDismissBoxState(
            confirmValueChange = { value ->
                if (value == SwipeToDismissBoxValue.EndToStart) {
                    onSwipeMarkRead.invoke()
                    false
                } else {
                    true
                }
            },
        )
    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = true,
        backgroundContent = {
            Box(
                modifier = Modifier.fillMaxSize().background(colorResource(R.color.download)),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_eye_24dp),
                    contentDescription = stringResource(R.string.read),
                    tint = Color.White,
                    modifier = Modifier.padding(end = 21.dp).size(24.dp),
                )
            }
        },
        modifier = modifier,
    ) {
        RecentChapterRowSurface(
            item = item,
            onClick = onClick,
            onLongClick = onLongClick,
            onCoverClick = onCoverClick,
            onDownloadClick = onDownloadClick,
            onRemoveHistoryClick = onRemoveHistoryClick,
            onToggleExtraChapters = onToggleExtraChapters,
            onSubChapterClick = onSubChapterClick,
            onSubChapterLongClick = onSubChapterLongClick,
            onSubDownloadClick = onSubDownloadClick,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentChapterRowSurface(
    item: RecentChapterUiState,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
    onLongClick: () -> Unit = {},
    onCoverClick: (() -> Unit)? = null,
    onDownloadClick: () -> Unit = {},
    onRemoveHistoryClick: () -> Unit = {},
    onToggleExtraChapters: () -> Unit = {},
    onSubChapterClick: (RecentChapterUiState) -> Unit = {},
    onSubChapterLongClick: (RecentChapterUiState) -> Unit = {},
    onSubDownloadClick: (RecentChapterUiState) -> Unit = {},
) {
    val coverClick = onCoverClick ?: onClick
    Surface(
        color = Color.Transparent,
        modifier =
            modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick,
                ),
    ) {
        Column {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MangaCover(
                    model = item.coverModel,
                    modifier =
                        Modifier
                            .width(if (item.smallCover) 40.dp else 60.dp)
                            .height(if (item.smallCover) 40.dp else 80.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { coverClick() },
                    contentDescription = stringResource(R.string.cover_of_image),
                )
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .padding(start = 12.dp),
                ) {
                    Text(
                        text = item.titleText,
                        style = MaterialTheme.typography.titleMedium,
                        color =
                            if (item.read) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!item.subtitleText.isNullOrBlank()) {
                        Text(
                            text = item.subtitleText,
                            style = MaterialTheme.typography.bodyMedium,
                            color =
                                if (item.read) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!item.timestampText.isNullOrBlank()) {
                        Text(
                            text = item.timestampText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (item.showDownloadButton && item.downloadState != null) {
                    ChapterDownloadButton(
                        state = item.downloadState,
                        progress = item.downloadProgress,
                        onClick = onDownloadClick,
                    )
                }
                if (item.showRemoveHistory) {
                    IconButton(onClick = onRemoveHistoryClick) {
                        Icon(
                            imageVector = Icons.Filled.VisibilityOff,
                            contentDescription = stringResource(R.string.reset_chapter_history),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                if (item.showExpandToggle) {
                    IconButton(onClick = onToggleExtraChapters) {
                        Icon(
                            imageVector =
                                if (item.extraChaptersExpanded) {
                                    Icons.Filled.KeyboardArrowUp
                                } else {
                                    Icons.Filled.KeyboardArrowDown
                                },
                            contentDescription = stringResource(R.string.show_more_chapters),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            if (item.extraChaptersExpanded && item.extraChapters.isNotEmpty()) {
                Column(
                    modifier =
                        Modifier.padding(
                            start = if (item.smallCover) 64.dp else 84.dp,
                            end = 12.dp,
                        ),
                ) {
                    item.extraChapters.forEach { sub ->
                        RecentSubChapterRow(
                            item = sub,
                            onClick = { onSubChapterClick(sub) },
                            onLongClick = { onSubChapterLongClick(sub) },
                            onDownloadClick = { onSubDownloadClick(sub) },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentSubChapterRow(
    item: RecentChapterUiState,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDownloadClick: () -> Unit,
) {
    Surface(
        color = Color.Transparent,
        modifier =
            Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick,
                ),
    ) {
        Row(
            modifier = Modifier.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.titleText,
                    style = MaterialTheme.typography.bodyMedium,
                    color =
                        if (item.read) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!item.subtitleText.isNullOrBlank()) {
                    Text(
                        text = item.subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (item.showDownloadButton && item.downloadState != null) {
                ChapterDownloadButton(
                    state = item.downloadState,
                    progress = item.downloadProgress,
                    onClick = onDownloadClick,
                )
            }
        }
    }
}

private fun fakeRecentsState() =
    RecentsUiState(
        viewType = RecentsViewTab.GroupedAll,
        sections =
            listOf(
                RecentsSectionUiState(
                    id = "continue",
                    headerText = "Continue reading",
                    type = RecentsSectionType.ContinueReading,
                    footerText = "View history",
                    items =
                        listOf(
                            RecentChapterUiState(
                                id = 11,
                                mangaId = 1,
                                coverModel = null,
                                titleText = "Example Series",
                                subtitleText = "Chapter 12",
                                timestampText = "Read 2 days ago",
                                downloadState = ChapterDownloadUiState.Downloaded,
                                showRemoveHistory = true,
                                extraChapters =
                                    listOf(
                                        RecentChapterUiState(
                                            id = 10,
                                            mangaId = 1,
                                            coverModel = null,
                                            titleText = "Chapter 11",
                                            subtitleText = "Read 3 days ago",
                                            read = true,
                                        ),
                                    ),
                                extraChaptersExpanded = true,
                            ),
                        ),
                ),
                RecentsSectionUiState(
                    id = "new",
                    headerText = "New chapters",
                    type = RecentsSectionType.NewChapters,
                    footerText = "View all updates",
                    items =
                        listOf(
                            RecentChapterUiState(
                                id = 21,
                                mangaId = 2,
                                coverModel = null,
                                titleText = "Chapter 5",
                                subtitleText = "Another Series",
                                timestampText = "Fetched 1 hour ago",
                            ),
                        ),
                ),
            ),
    )

@Preview(name = "RecentsScreen", showBackground = true)
@Composable
private fun RecentsScreenPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            RecentsScreen(state = fakeRecentsState(), showTabs = true)
        }
    }
}

@Preview(name = "RecentsScreen (Night)", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun RecentsScreenNightPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            RecentsScreen(state = fakeRecentsState(), showTabs = true)
        }
    }
}
