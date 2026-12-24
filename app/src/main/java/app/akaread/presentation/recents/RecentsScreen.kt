package app.akaread.presentation.recents

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.data.download.DownloadQueueSort
import app.akaread.presentation.browse.TriStateCheckboxRow
import app.akaread.presentation.browse.TriStateFilterState
import app.akaread.presentation.core.components.AkaDropdownMenu
import app.akaread.presentation.core.components.AkaDropdownMenuItem
import app.akaread.presentation.core.components.EmptyScreen
import app.akaread.presentation.core.components.ErrorScreen
import app.akaread.presentation.core.components.HostWindowBlurEffect
import app.akaread.presentation.core.components.LoadingScreen
import app.akaread.presentation.core.components.MangaCover
import app.akaread.presentation.core.components.SheetCardDivider
import app.akaread.presentation.core.components.SheetCardGroup
import app.akaread.presentation.core.components.SheetDragHandle
import app.akaread.presentation.core.components.SheetHeader
import app.akaread.presentation.manga.ChapterAccessUiState
import app.akaread.presentation.manga.ChapterDownloadButton
import app.akaread.presentation.manga.ChapterDownloadUiState
import app.akaread.ui.main.compose.rememberBlurBarsEnabled
import app.akaread.ui.recents.UpNextEntry
import app.akaread.ui.recents.UpNextShelf
import app.akaread.ui.recents.UpdatesFilterState
import app.akaread.util.compose.AppComposeTheme
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
fun RecentsScreen(
    state: RecentsUiState,
    modifier: Modifier = Modifier,
    onItemClick: (RecentChapterUiState) -> Unit = {},
    onItemLongClick: (RecentChapterUiState) -> Unit = {},
    onCoverClick: ((RecentChapterUiState) -> Unit)? = null,
    onDownloadClick: (RecentChapterUiState) -> Unit = {},
    onAddToLibraryClick: ((RecentChapterUiState) -> Unit)? = null,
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
    onDownloadItemClick: (DownloadUiState) -> Unit = {},
    showTabs: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    topBarBottomPxProvider: (() -> Int)? = null,
    nestedScrollConnection: NestedScrollConnection? = null,
    listState: LazyListState = rememberLazyListState(),
    activeDownloadMenuKey: String? = null,
    onDismissDownloadMenu: () -> Unit = {},
    onStartDownloadNow: (RecentChapterUiState) -> Unit = {},
    onDeleteDownload: (RecentChapterUiState) -> Unit = {},
    onSwipeMarkRead: ((RecentChapterUiState) -> Unit)? = null,
    onClearQueueClick: (() -> Unit)? = null,
    onForceBypassClick: (() -> Unit)? = null,
    forceBypassEnabled: Boolean = false,
    onMoveDownloadToTop: ((DownloadUiState) -> Unit)? = null,
    onMoveDownloadToBottom: ((DownloadUiState) -> Unit)? = null,
    onMoveSeriesToTop: ((DownloadUiState) -> Unit)? = null,
    onMoveSeriesToBottom: ((DownloadUiState) -> Unit)? = null,
    onCancelSeries: ((DownloadUiState) -> Unit)? = null,
    onReorderDownloads: ((List<Long>) -> Unit)? = null,
    onSortDownloads: ((DownloadQueueSort) -> Unit)? = null,
    onDismissUpcomingSheet: () -> Unit = {},
    onUpcomingMangaClick: (Long) -> Unit = {},
    onCheckDueUpcoming: (() -> Unit)? = null,
    onExportUpcomingCalendar: (() -> Unit)? = null,
    onUpdatesFilterClick: () -> Unit = {},
    onDismissUpdatesFilterSheet: () -> Unit = {},
    onUpdatesFilterChange: (UpdatesFilterState) -> Unit = {},
    onResetUpdatesFilters: () -> Unit = {},
    onUpNextClick: (UpNextEntry) -> Unit = {},
    onUpNextSeriesClick: (Long) -> Unit = {},
) {
    val pullToRefreshState = rememberPullToRefreshState()
    val density = LocalDensity.current
    val defaultTopBarBottomPx = with(density) { contentPadding.calculateTopPadding().roundToPx() }
    val indicatorTopOverlapPx = with(density) { 24.dp.roundToPx() }
    val pullRefreshIndicator: @Composable BoxScope.() -> Unit = {
        PullToRefreshDefaults.LoadingIndicator(
            state = pullToRefreshState,
            isRefreshing = state.isRefreshing,
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .offset {
                        val visibleTopPx =
                            topBarBottomPxProvider?.invoke()?.takeIf { it > 0 } ?: defaultTopBarBottomPx
                        IntOffset(0, (visibleTopPx - indicatorTopOverlapPx).coerceAtLeast(0))
                    },
        )
    }
    val scrollModifier =
        if (nestedScrollConnection != null) {
            Modifier.nestedScroll(nestedScrollConnection)
        } else {
            Modifier
        }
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
                    LoadingScreen(modifier = Modifier.padding(contentPadding))
                }
                state.errorMessage != null && state.sections.isEmpty() && state.items.isEmpty() -> {
                    ErrorScreen(
                        message = state.errorMessage,
                        onRetry = onRefresh,
                        modifier = Modifier.fillMaxSize().padding(contentPadding),
                    )
                }
                state.sections.isEmpty() && state.items.isEmpty() -> {
                    val emptyContent: @Composable () -> Unit = {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(contentPadding),
                        ) {
                            if (state.viewType.isUpdates) {
                                UpdatesFilterBar(
                                    filter = state.updatesFilter,
                                    onFilterClick = onUpdatesFilterClick,
                                    onFilterChange = onUpdatesFilterChange,
                                    modifier = Modifier.align(Alignment.TopStart),
                                )
                            }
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
                                modifier = Modifier.fillMaxWidth().align(Alignment.Center),
                            )
                        }
                    }
                    if (onRefresh != null) {
                        PullToRefreshBox(
                            isRefreshing = state.isRefreshing,
                            onRefresh = onRefresh,
                            state = pullToRefreshState,
                            indicator = pullRefreshIndicator,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            emptyContent()
                        }
                    } else {
                        emptyContent()
                    }
                }
                onRefresh != null -> {
                    PullToRefreshBox(
                        isRefreshing = state.isRefreshing,
                        onRefresh = onRefresh,
                        state = pullToRefreshState,
                        indicator = pullRefreshIndicator,
                        modifier = Modifier.fillMaxSize().then(scrollModifier),
                    ) {
                        RecentsList(
                            state = state,
                            listState = listState,
                            contentPadding = contentPadding,
                            activeDownloadMenuKey = activeDownloadMenuKey,
                            onDismissDownloadMenu = onDismissDownloadMenu,
                            onStartDownloadNow = onStartDownloadNow,
                            onDeleteDownload = onDeleteDownload,
                            onItemClick = onItemClick,
                            onItemLongClick = onItemLongClick,
                            onCoverClick = onCoverClick,
                            onDownloadClick = onDownloadClick,
                            onAddToLibraryClick = onAddToLibraryClick,
                            onRemoveHistoryClick = onRemoveHistoryClick,
                            onToggleExtraChapters = onToggleExtraChapters,
                            onSubChapterClick = onSubChapterClick,
                            onSubChapterLongClick = onSubChapterLongClick,
                            onSectionFooterClick = onSectionFooterClick,
                            onSwipeMarkRead = onSwipeMarkRead,
                            onUpdatesFilterClick = onUpdatesFilterClick,
                            onUpdatesFilterChange = onUpdatesFilterChange,
                            onUpNextClick = onUpNextClick,
                            onUpNextSeriesClick = onUpNextSeriesClick,
                        )
                    }
                }
                else -> {
                    RecentsList(
                        state = state,
                        listState = listState,
                        contentPadding = contentPadding,
                        modifier = scrollModifier,
                        activeDownloadMenuKey = activeDownloadMenuKey,
                        onDismissDownloadMenu = onDismissDownloadMenu,
                        onStartDownloadNow = onStartDownloadNow,
                        onDeleteDownload = onDeleteDownload,
                        onItemClick = onItemClick,
                        onItemLongClick = onItemLongClick,
                        onCoverClick = onCoverClick,
                        onDownloadClick = onDownloadClick,
                        onAddToLibraryClick = onAddToLibraryClick,
                        onRemoveHistoryClick = onRemoveHistoryClick,
                        onToggleExtraChapters = onToggleExtraChapters,
                        onSubChapterClick = onSubChapterClick,
                        onSubChapterLongClick = onSubChapterLongClick,
                        onSectionFooterClick = onSectionFooterClick,
                        onSwipeMarkRead = onSwipeMarkRead,
                        onUpdatesFilterClick = onUpdatesFilterClick,
                        onUpdatesFilterChange = onUpdatesFilterChange,
                        onUpNextClick = onUpNextClick,
                        onUpNextSeriesClick = onUpNextSeriesClick,
                    )
                }
            }
        }
    }

    if (state.upcomingSheetVisible) {
        HostWindowBlurEffect()
        val blurEnabled = rememberBlurBarsEnabled()
        ModalBottomSheet(
            onDismissRequest = onDismissUpcomingSheet,
            containerColor =
                if (blurEnabled) {
                    MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.9f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
        ) {
            UpcomingSheetContent(
                groups = state.upcomingGroups,
                onMangaClick = onUpcomingMangaClick,
                dueCount = state.upcomingDueCount,
                isRefreshing = state.isRefreshing,
                onCheckDueClick = onCheckDueUpcoming,
                onExportCalendarClick = onExportUpcomingCalendar,
            )
        }
    }

    if (state.updatesFilterSheetVisible) {
        HostWindowBlurEffect()
        val blurEnabled = rememberBlurBarsEnabled()
        ModalBottomSheet(
            onDismissRequest = onDismissUpdatesFilterSheet,
            dragHandle = null,
            containerColor =
                if (blurEnabled) {
                    MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.9f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
        ) {
            UpdatesFilterSheetContent(
                filter = state.updatesFilter,
                onFilterChange = onUpdatesFilterChange,
                onReset = onResetUpdatesFilters,
            )
        }
    }
}

@Composable
private fun UpdatesFilterBar(
    filter: UpdatesFilterState,
    onFilterClick: () -> Unit,
    onFilterChange: (UpdatesFilterState) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(
            selected = filter.isActive,
            onClick = onFilterClick,
            label = { Text(stringResource(R.string.filter)) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.FilterList,
                    contentDescription = null,
                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                )
            },
        )
        ActiveUpdatesFilterChip(
            label = stringResource(R.string.downloaded),
            state = filter.downloaded,
            onClick = { onFilterChange(filter.copy(downloaded = filter.downloaded.next())) },
        )
        ActiveUpdatesFilterChip(
            label = stringResource(R.string.unread),
            state = filter.unread,
            onClick = { onFilterChange(filter.copy(unread = filter.unread.next())) },
        )
        ActiveUpdatesFilterChip(
            label = stringResource(R.string.started),
            state = filter.started,
            onClick = { onFilterChange(filter.copy(started = filter.started.next())) },
        )
        ActiveUpdatesFilterChip(
            label = stringResource(R.string.bookmarked),
            state = filter.bookmarked,
            onClick = { onFilterChange(filter.copy(bookmarked = filter.bookmarked.next())) },
        )
    }
}

@Composable
private fun ActiveUpdatesFilterChip(
    label: String,
    state: TriStateFilterState,
    onClick: () -> Unit,
) {
    if (state == TriStateFilterState.IGNORE) return
    FilterChip(
        selected = true,
        onClick = onClick,
        label = { Text(label) },
        colors =
            if (state == TriStateFilterState.EXCLUDE) {
                FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.errorContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onErrorContainer,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onErrorContainer,
                )
            } else {
                FilterChipDefaults.filterChipColors()
            },
        leadingIcon = {
            Icon(
                imageVector =
                    if (state == TriStateFilterState.INCLUDE) {
                        Icons.Filled.Check
                    } else {
                        Icons.Filled.Close
                    },
                contentDescription = null,
                modifier = Modifier.size(FilterChipDefaults.IconSize),
            )
        },
    )
}

@Composable
private fun UpdatesFilterSheetContent(
    filter: UpdatesFilterState,
    onFilterChange: (UpdatesFilterState) -> Unit,
    onReset: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
    ) {
        SheetDragHandle()
        SheetHeader(
            title = stringResource(R.string.filter),
            trailing = {
                TextButton(
                    onClick = onReset,
                    enabled = filter.isActive,
                ) {
                    Text(stringResource(R.string.reset))
                }
            },
        )
        SheetCardGroup {
            TriStateCheckboxRow(
                label = stringResource(R.string.downloaded),
                state = filter.downloaded,
                onStateChange = { onFilterChange(filter.copy(downloaded = it)) },
            )
            SheetCardDivider()
            TriStateCheckboxRow(
                label = stringResource(R.string.unread),
                state = filter.unread,
                onStateChange = { onFilterChange(filter.copy(unread = it)) },
            )
            SheetCardDivider()
            TriStateCheckboxRow(
                label = stringResource(R.string.started),
                state = filter.started,
                onStateChange = { onFilterChange(filter.copy(started = it)) },
            )
            SheetCardDivider()
            TriStateCheckboxRow(
                label = stringResource(R.string.bookmarked),
                state = filter.bookmarked,
                onStateChange = { onFilterChange(filter.copy(bookmarked = it)) },
            )
        }
    }
}

private const val CONTENT_TYPE_UP_NEXT_SHELF = "recents-up-next-shelf"
private const val CONTENT_TYPE_UPDATES_FILTER = "recents-updates-filter"
private const val CONTENT_TYPE_SECTION_HEADER = "recents-section-header"
private const val CONTENT_TYPE_CHAPTER_ROW = "recents-chapter-row"
private const val CONTENT_TYPE_SECTION_FOOTER = "recents-section-footer"
private const val CONTENT_TYPE_LOADING = "recents-loading"

private fun buildStableItemKeys(
    prefix: String,
    items: List<RecentChapterUiState>,
): List<String> {
    if (items.isEmpty()) return emptyList()
    val seen = HashMap<String, Int>(items.size)
    return items.map { item ->
        val base = "$prefix-${item.key}"
        val count = seen.getOrDefault(base, 0)
        seen[base] = count + 1
        if (count == 0) base else "$base#$count"
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RecentsList(
    state: RecentsUiState,
    listState: LazyListState,
    contentPadding: PaddingValues,
    activeDownloadMenuKey: String?,
    onDismissDownloadMenu: () -> Unit,
    onStartDownloadNow: (RecentChapterUiState) -> Unit,
    onDeleteDownload: (RecentChapterUiState) -> Unit,
    onItemClick: (RecentChapterUiState) -> Unit,
    onItemLongClick: (RecentChapterUiState) -> Unit,
    onCoverClick: ((RecentChapterUiState) -> Unit)?,
    onDownloadClick: (RecentChapterUiState) -> Unit,
    onAddToLibraryClick: ((RecentChapterUiState) -> Unit)?,
    onRemoveHistoryClick: (RecentChapterUiState) -> Unit,
    onToggleExtraChapters: (RecentChapterUiState) -> Unit,
    onSubChapterClick: (RecentChapterUiState) -> Unit,
    onSubChapterLongClick: (RecentChapterUiState) -> Unit,
    onSectionFooterClick: (RecentsSectionUiState) -> Unit,
    onSwipeMarkRead: ((RecentChapterUiState) -> Unit)?,
    onUpdatesFilterClick: () -> Unit,
    onUpdatesFilterChange: (UpdatesFilterState) -> Unit,
    onUpNextClick: (UpNextEntry) -> Unit,
    onUpNextSeriesClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sectionKeys =
        remember(state.sections) {
            state.sections.map { section -> buildStableItemKeys(section.id, section.items) }
        }
    val flatKeys =
        remember(state.items) {
            buildStableItemKeys("flat", state.items)
        }
    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        modifier = modifier.fillMaxSize(),
    ) {
        if (!state.viewType.isUpdates && state.upNextEntries.isNotEmpty()) {
            item(key = "up-next-shelf", contentType = CONTENT_TYPE_UP_NEXT_SHELF) {
                UpNextShelf(
                    entries = state.upNextEntries,
                    onEntryClick = onUpNextClick,
                    onSeriesClick = onUpNextSeriesClick,
                    modifier = Modifier.animateItem(),
                )
            }
        }
        if (state.viewType.isUpdates) {
            item(key = "updates-filter-bar", contentType = CONTENT_TYPE_UPDATES_FILTER) {
                UpdatesFilterBar(
                    filter = state.updatesFilter,
                    onFilterClick = onUpdatesFilterClick,
                    onFilterChange = onUpdatesFilterChange,
                    modifier = Modifier.animateItem(),
                )
            }
        }
        if (state.sections.isNotEmpty()) {
            state.sections.forEachIndexed { sectionIndex, section ->
                val showHeader =
                    section.headerText != null ||
                        (sectionIndex == 0 && state.lastUpdatedText != null)
                if (showHeader) {
                    item(key = "section-${section.id}", contentType = CONTENT_TYPE_SECTION_HEADER) {
                        Column(modifier = Modifier.fillMaxWidth().animateItem()) {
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
                val keysForSection = sectionKeys[sectionIndex]
                itemsIndexed(
                    items = section.items,
                    key = { index, _ -> keysForSection[index] },
                    contentType = { _, _ -> CONTENT_TYPE_CHAPTER_ROW },
                ) { _, item ->
                    val showAddToLibrary = shouldShowInlineAddToLibrary(item, state.viewType, state.selectionMode)
                    RecentChapterRow(
                        item = item,
                        modifier = Modifier.animateItem(),
                        activeDownloadMenuKey = activeDownloadMenuKey,
                        onDismissDownloadMenu = onDismissDownloadMenu,
                        onStartDownloadNow = onStartDownloadNow,
                        onDeleteDownload = onDeleteDownload,
                        onClick = { onItemClick(item) },
                        onLongClick = { onItemLongClick(item) },
                        onCoverClick = onCoverClick?.let { handler -> { handler(item) } },
                        onDownloadClick = { onDownloadClick(item) },
                        showAddToLibrary = showAddToLibrary,
                        onAddToLibraryClick = onAddToLibraryClick?.let { handler -> { handler(item) } },
                        onRemoveHistoryClick = { onRemoveHistoryClick(item) },
                        onToggleExtraChapters = { onToggleExtraChapters(item) },
                        onSubChapterClick = onSubChapterClick,
                        onSubChapterLongClick = onSubChapterLongClick,
                        onSubDownloadClick = onDownloadClick,
                        onSwipeMarkRead = if (state.selectionMode) null else onSwipeMarkRead?.let { handler -> { handler(item) } },
                    )
                }
                if (section.footerText != null) {
                    item(key = "footer-${section.id}", contentType = CONTENT_TYPE_SECTION_FOOTER) {
                        RecentsSectionFooter(
                            text = section.footerText,
                            onClick = { onSectionFooterClick(section) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        } else {
            itemsIndexed(
                items = state.items,
                key = { index, _ -> flatKeys[index] },
                contentType = { _, _ -> CONTENT_TYPE_CHAPTER_ROW },
            ) { _, item ->
                val showAddToLibrary = shouldShowInlineAddToLibrary(item, state.viewType, state.selectionMode)
                RecentChapterRow(
                    item = item,
                    modifier = Modifier.animateItem(),
                    activeDownloadMenuKey = activeDownloadMenuKey,
                    onDismissDownloadMenu = onDismissDownloadMenu,
                    onStartDownloadNow = onStartDownloadNow,
                    onDeleteDownload = onDeleteDownload,
                    onClick = { onItemClick(item) },
                    onLongClick = { onItemLongClick(item) },
                    onCoverClick = onCoverClick?.let { handler -> { handler(item) } },
                    onDownloadClick = { onDownloadClick(item) },
                    showAddToLibrary = showAddToLibrary,
                    onAddToLibraryClick = onAddToLibraryClick?.let { handler -> { handler(item) } },
                    onRemoveHistoryClick = { onRemoveHistoryClick(item) },
                    onToggleExtraChapters = { onToggleExtraChapters(item) },
                    onSubChapterClick = onSubChapterClick,
                    onSubChapterLongClick = onSubChapterLongClick,
                    onSubDownloadClick = onDownloadClick,
                    onSwipeMarkRead = if (state.selectionMode) null else onSwipeMarkRead?.let { handler -> { handler(item) } },
                )
            }
        }
        if (state.isLoading) {
            item(key = "recents-loading", contentType = CONTENT_TYPE_LOADING) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .animateItem()
                            .padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    LoadingIndicator()
                }
            }
        }
    }
}

@Composable
private fun RecentsSectionFooter(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = Color.Transparent,
        modifier =
            modifier
                .fillMaxWidth()
                .clickable { onClick() },
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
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
    activeDownloadMenuKey: String? = null,
    onDismissDownloadMenu: () -> Unit = {},
    onStartDownloadNow: (RecentChapterUiState) -> Unit = {},
    onDeleteDownload: (RecentChapterUiState) -> Unit = {},
    onClick: () -> Unit = {},
    onLongClick: () -> Unit = {},
    onCoverClick: (() -> Unit)? = null,
    onDownloadClick: () -> Unit = {},
    showAddToLibrary: Boolean = false,
    onAddToLibraryClick: (() -> Unit)? = null,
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
            activeDownloadMenuKey = activeDownloadMenuKey,
            onDismissDownloadMenu = onDismissDownloadMenu,
            onStartDownloadNow = onStartDownloadNow,
            onDeleteDownload = onDeleteDownload,
            onClick = onClick,
            onLongClick = onLongClick,
            onCoverClick = onCoverClick,
            onDownloadClick = onDownloadClick,
            showAddToLibrary = showAddToLibrary,
            onAddToLibraryClick = onAddToLibraryClick,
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
            if (dismissState.dismissDirection != SwipeToDismissBoxValue.Settled) {
                Box(
                    modifier = Modifier.fillMaxSize().background(colorResource(R.color.download)),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Icon(
                        painter =
                            painterResource(
                                if (item.read) R.drawable.ic_eye_off_24dp else R.drawable.ic_eye_24dp,
                            ),
                        contentDescription =
                            stringResource(
                                if (item.read) R.string.mark_as_unread else R.string.mark_as_read,
                            ),
                        tint = Color.White,
                        modifier = Modifier.padding(end = 21.dp).size(24.dp),
                    )
                }
            }
        },
        modifier = modifier,
    ) {
        RecentChapterRowSurface(
            item = item,
            activeDownloadMenuKey = activeDownloadMenuKey,
            onDismissDownloadMenu = onDismissDownloadMenu,
            onStartDownloadNow = onStartDownloadNow,
            onDeleteDownload = onDeleteDownload,
            onClick = onClick,
            onLongClick = onLongClick,
            onCoverClick = onCoverClick,
            onDownloadClick = onDownloadClick,
            showAddToLibrary = showAddToLibrary,
            onAddToLibraryClick = onAddToLibraryClick,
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
    activeDownloadMenuKey: String? = null,
    onDismissDownloadMenu: () -> Unit = {},
    onStartDownloadNow: (RecentChapterUiState) -> Unit = {},
    onDeleteDownload: (RecentChapterUiState) -> Unit = {},
    onClick: () -> Unit = {},
    onLongClick: () -> Unit = {},
    onCoverClick: (() -> Unit)? = null,
    onDownloadClick: () -> Unit = {},
    showAddToLibrary: Boolean = false,
    onAddToLibraryClick: (() -> Unit)? = null,
    onRemoveHistoryClick: () -> Unit = {},
    onToggleExtraChapters: () -> Unit = {},
    onSubChapterClick: (RecentChapterUiState) -> Unit = {},
    onSubChapterLongClick: (RecentChapterUiState) -> Unit = {},
    onSubDownloadClick: (RecentChapterUiState) -> Unit = {},
) {
    val coverClick = onCoverClick ?: onClick
    val isAccessLocked = item.contentAccess is ChapterAccessUiState.Locked
    val scheduledAccess = item.contentAccess as? ChapterAccessUiState.Scheduled
    val isAccessUnlocked = item.contentAccess is ChapterAccessUiState.Unlocked
    val thumbnailAlpha =
        when {
            item.read || isAccessLocked -> 0.54f
            scheduledAccess != null -> 0.65f
            else -> 1f
        }
    val titleColor =
        when {
            item.selected -> MaterialTheme.colorScheme.primary
            item.read || isAccessLocked -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (isAccessLocked) 0.54f else 1f)
            scheduledAccess != null -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
            else -> MaterialTheme.colorScheme.onSurface
        }
    val subtitleColor =
        when {
            isAccessLocked -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.54f)
            scheduledAccess != null -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
            item.read -> MaterialTheme.colorScheme.onSurfaceVariant
            else -> MaterialTheme.colorScheme.onSurface
        }
    val metaColor =
        when {
            isAccessLocked -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.54f)
            scheduledAccess != null -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    val rowColor =
        if (item.selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        } else {
            MaterialTheme.colorScheme.surface
        }
    Surface(
        color = rowColor,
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (item.bookmarked) {
                            Icon(
                                imageVector = Icons.Filled.Bookmark,
                                contentDescription = stringResource(R.string.bookmarked),
                                tint =
                                    if (item.read) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Text(
                            text = item.titleText,
                            style = MaterialTheme.typography.titleMedium,
                            color = titleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isAccessUnlocked) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Rounded.LockOpen,
                                contentDescription = stringResource(R.string.chapter_unlocked),
                                tint =
                                    if (item.read) {
                                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.54f)
                                    } else {
                                        MaterialTheme.colorScheme.secondary
                                    },
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        if (item.hasMusic) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = stringResource(R.string.chapter_has_bgm),
                                tint =
                                    if (item.read || isAccessLocked) {
                                        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.54f)
                                    } else {
                                        MaterialTheme.colorScheme.tertiary
                                    },
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                    if (!item.subtitleText.isNullOrBlank()) {
                        Text(
                            text = item.subtitleText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = subtitleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!item.timestampText.isNullOrBlank()) {
                        Text(
                            text = item.timestampText,
                            style = MaterialTheme.typography.bodySmall,
                            color = metaColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (scheduledAccess != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 2.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = scheduledAccess.unlockLabel,
                                tint = metaColor,
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = scheduledAccess.unlockLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = metaColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (item.chapterThumbnailModel != null && item.extraChapters.isEmpty()) {
                    RecentChapterThumbnail(
                        model = item.chapterThumbnailModel,
                        aspectRatio = item.chapterThumbnailAspectRatio,
                        height = 40.dp,
                        minWidth = 32.dp,
                        maxWidth = 68.dp,
                        alpha = thumbnailAlpha,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                if (item.selected) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = stringResource(R.string.selection),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(8.dp).size(24.dp),
                    )
                } else if (item.showDownloadButton && item.downloadState != null) {
                    AnchoredDownloadButton(
                        state = item.downloadState,
                        progress = item.downloadProgress,
                        menuExpanded = activeDownloadMenuKey == item.key,
                        onClick = onDownloadClick,
                        onDismissMenu = onDismissDownloadMenu,
                        onStartNow = { onStartDownloadNow(item) },
                        onDelete = { onDeleteDownload(item) },
                    )
                } else if (isAccessLocked) {
                    Box(
                        modifier = Modifier.size(40.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = stringResource(R.string.chapter_locked),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                if (showAddToLibrary && onAddToLibraryClick != null) {
                    FilledTonalIconButton(
                        onClick = onAddToLibraryClick,
                        modifier = Modifier.padding(horizontal = 2.dp).size(36.dp),
                        colors =
                            IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FavoriteBorder,
                            contentDescription = stringResource(R.string.add_to_library),
                            modifier = Modifier.size(18.dp),
                        )
                    }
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
                    val chevronRotation by animateFloatAsState(
                        targetValue = if (item.extraChaptersExpanded) 180f else 0f,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "recentsChevronRotation",
                    )
                    IconButton(onClick = onToggleExtraChapters) {
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowDown,
                            contentDescription = stringResource(R.string.show_more_chapters),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = item.extraChaptersExpanded && item.extraChapters.isNotEmpty(),
                enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
            ) {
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
                            menuExpanded = activeDownloadMenuKey == sub.key,
                            onDismissDownloadMenu = onDismissDownloadMenu,
                            onStartDownloadNow = { onStartDownloadNow(sub) },
                            onDeleteDownload = { onDeleteDownload(sub) },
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
    menuExpanded: Boolean,
    onDismissDownloadMenu: () -> Unit,
    onStartDownloadNow: () -> Unit,
    onDeleteDownload: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDownloadClick: () -> Unit,
) {
    if (item.isPlaceholder) {
        Text(
            text = item.titleText,
            style = MaterialTheme.typography.labelMedium,
            fontStyle = FontStyle.Italic,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        return
    }
    val isAccessLocked = item.contentAccess is ChapterAccessUiState.Locked
    val scheduledAccess = item.contentAccess as? ChapterAccessUiState.Scheduled
    val isAccessUnlocked = item.contentAccess is ChapterAccessUiState.Unlocked
    val thumbnailAlpha =
        when {
            item.read || isAccessLocked -> 0.54f
            scheduledAccess != null -> 0.65f
            else -> 1f
        }
    val subTitleColor =
        when {
            item.selected -> MaterialTheme.colorScheme.primary
            isAccessLocked -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.54f)
            scheduledAccess != null -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
            item.read -> MaterialTheme.colorScheme.onSurfaceVariant
            else -> MaterialTheme.colorScheme.onSurface
        }
    val subMetaColor =
        when {
            isAccessLocked -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.54f)
            scheduledAccess != null -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    Surface(
        color =
            if (item.selected) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
            } else {
                Color.Transparent
            },
        shape = RoundedCornerShape(8.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick,
                ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (item.chapterThumbnailModel != null) {
                RecentChapterThumbnail(
                    model = item.chapterThumbnailModel,
                    aspectRatio = item.chapterThumbnailAspectRatio,
                    height = 36.dp,
                    minWidth = 30.dp,
                    maxWidth = 64.dp,
                    alpha = thumbnailAlpha,
                    modifier = Modifier.padding(end = 10.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (item.bookmarked) {
                        Icon(
                            imageVector = Icons.Filled.Bookmark,
                            contentDescription = stringResource(R.string.bookmarked),
                            tint =
                                if (item.read) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Text(
                        text = item.titleText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = subTitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isAccessUnlocked) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Rounded.LockOpen,
                            contentDescription = stringResource(R.string.chapter_unlocked),
                            tint =
                                if (item.read) {
                                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.54f)
                                } else {
                                    MaterialTheme.colorScheme.secondary
                                },
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    if (item.hasMusic) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = stringResource(R.string.chapter_has_bgm),
                            tint =
                                if (item.read || isAccessLocked) {
                                    MaterialTheme.colorScheme.tertiary.copy(alpha = 0.54f)
                                } else {
                                    MaterialTheme.colorScheme.tertiary
                                },
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
                if (!item.subtitleText.isNullOrBlank() || scheduledAccess != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 1.dp),
                    ) {
                        if (!item.subtitleText.isNullOrBlank()) {
                            Text(
                                text = item.subtitleText,
                                style = MaterialTheme.typography.bodySmall,
                                color = subMetaColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                        if (scheduledAccess != null) {
                            if (!item.subtitleText.isNullOrBlank()) {
                                Text(
                                    text = " • ",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = subMetaColor,
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = scheduledAccess.unlockLabel,
                                tint = subMetaColor,
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = scheduledAccess.unlockLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = subMetaColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            if (item.selected) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = stringResource(R.string.selection),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 8.dp).size(22.dp),
                )
            } else if (item.showDownloadButton && item.downloadState != null) {
                AnchoredDownloadButton(
                    state = item.downloadState,
                    progress = item.downloadProgress,
                    menuExpanded = menuExpanded,
                    onClick = onDownloadClick,
                    onDismissMenu = onDismissDownloadMenu,
                    onStartNow = onStartDownloadNow,
                    onDelete = onDeleteDownload,
                )
            } else if (isAccessLocked) {
                Box(
                    modifier = Modifier.size(36.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = stringResource(R.string.chapter_locked),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun RecentChapterThumbnail(
    model: Any,
    aspectRatio: Float,
    height: Dp,
    minWidth: Dp,
    maxWidth: Dp,
    alpha: Float,
    modifier: Modifier = Modifier,
) {
    var failed by remember(model) { mutableStateOf(false) }
    if (failed) return
    val clampedRatio = aspectRatio.coerceIn(0.67f, 2.0f)
    val width = (height.value * clampedRatio).dp.coerceIn(minWidth, maxWidth)
    val shape = RoundedCornerShape(8.dp)
    AsyncImage(
        model = model,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        onState = { state ->
            if (state is AsyncImagePainter.State.Error) {
                failed = true
            }
        },
        modifier =
            modifier
                .size(width = width, height = height)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(
                    width = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    shape = shape,
                ).alpha(alpha),
    )
}

@Composable
private fun AnchoredDownloadButton(
    state: ChapterDownloadUiState,
    progress: Float,
    menuExpanded: Boolean,
    onClick: () -> Unit,
    onDismissMenu: () -> Unit,
    onStartNow: () -> Unit,
    onDelete: () -> Unit,
) {
    Box {
        ChapterDownloadButton(
            state = state,
            progress = progress,
            onClick = onClick,
        )
        AkaDropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = onDismissMenu,
        ) {
            if (state == ChapterDownloadUiState.Pending) {
                AkaDropdownMenuItem(
                    text = stringResource(R.string.finding_downloads),
                    onClick = {},
                    enabled = false,
                )
            } else {
                if (state == ChapterDownloadUiState.Queued) {
                    AkaDropdownMenuItem(
                        text = stringResource(R.string.start_downloading_now),
                        onClick = {
                            onDismissMenu()
                            onStartNow()
                        },
                    )
                }
                AkaDropdownMenuItem(
                    text =
                        stringResource(
                            if (state == ChapterDownloadUiState.Downloaded) {
                                R.string.remove_download
                            } else {
                                R.string.cancel
                            },
                        ),
                    destructive = true,
                    onClick = {
                        onDismissMenu()
                        onDelete()
                    },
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
