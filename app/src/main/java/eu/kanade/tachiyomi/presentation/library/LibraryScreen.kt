package eu.kanade.tachiyomi.presentation.library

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.presentation.core.components.EmptyScreen
import eu.kanade.tachiyomi.presentation.core.components.ErrorScreen
import eu.kanade.tachiyomi.presentation.core.components.LoadingScreen
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import kotlin.math.pow
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    modifier: Modifier = Modifier,
    onCategorySelected: (Int) -> Unit = {},
    onCategoryLongPress: (Int) -> Unit = {},
    onRefresh: () -> Unit = {},
    onRetry: () -> Unit = {},
    onItemClick: (MangaItemUi) -> Unit = {},
    onItemLongClick: (MangaItemUi) -> Unit = {},
    onStartReadingClick: ((MangaItemUi) -> Unit)? = null,
    onSelectionAction: (LibrarySelectionAction) -> Unit = {},
    onGlobalSearchClick: () -> Unit = {},
    onPageScrollStateChanged: (categoryIndex: Int, isAtTop: Boolean, isScrolling: Boolean) -> Unit =
        { _, _, _ -> },
) {
    val categories = state.categories
    val safeSelectedIndex =
        if (categories.isEmpty()) 0 else state.selectedCategoryIndex.coerceIn(0, categories.lastIndex)

    val pagerState =
        rememberPagerState(initialPage = safeSelectedIndex) {
            categories.size.coerceAtLeast(1)
        }
    val currentSelected by rememberUpdatedState(safeSelectedIndex)
    val currentOnCategorySelected by rememberUpdatedState(onCategorySelected)

    LaunchedEffect(safeSelectedIndex) {
        if (pagerState.currentPage != safeSelectedIndex) {
            pagerState.animateScrollToPage(safeSelectedIndex)
        }
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            if (page != currentSelected) currentOnCategorySelected(page)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (categories.size > 1) {
                PrimaryScrollableTabRow(
                    selectedTabIndex = safeSelectedIndex,
                    modifier = Modifier.fillMaxWidth(),
                    edgePadding = 12.dp,
                ) {
                    categories.forEachIndexed { index, category ->
                        Tab(
                            selected = index == safeSelectedIndex,
                            onClick = { onCategorySelected(index) },
                            modifier =
                                Modifier.semantics {
                                    role = Role.Tab
                                    contentDescription = category.name
                                },
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = category.name,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (state.showCategoryNumberOfItems) {
                                        Spacer(Modifier.size(6.dp))
                                        CategoryCountPill(category.total)
                                    }
                                }
                            },
                        )
                    }
                }
            }

            val contentBlock: @Composable () -> Unit = {
                when {
                    state.errorMessage != null && !state.hasAnyItems ->
                        ErrorScreen(
                            message = state.errorMessage,
                            onRetry = onRetry,
                            modifier = Modifier.fillMaxSize(),
                        )
                    state.isLoading && state.itemsByCategory.isEmpty() ->
                        LoadingScreen(modifier = Modifier.fillMaxSize())
                    categories.isEmpty() || !state.hasAnyItems ->
                        EmptyScreen(
                            title = stringResource(R.string.library_is_empty_add_from_browse),
                            modifier = Modifier.fillMaxSize(),
                            icon = Icons.Outlined.FavoriteBorder,
                        )
                    else -> {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize(),
                            beyondViewportPageCount = 1,
                            key = { page -> categories.getOrNull(page)?.id ?: page },
                        ) { page ->
                            LibraryCategoryPage(
                                state = state,
                                categoryIndex = page,
                                onItemClick = onItemClick,
                                onItemLongClick = onItemLongClick,
                                onStartReadingClick = onStartReadingClick,
                                onGlobalSearchClick = onGlobalSearchClick,
                                onPageScrollStateChanged = onPageScrollStateChanged,
                            )
                        }
                    }
                }
            }
            if (state.refreshEnabled) {
                PullToRefreshBox(
                    isRefreshing = state.isRefreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier.weight(1f),
                ) {
                    contentBlock()
                }
            } else {
                Box(modifier = Modifier.weight(1f)) {
                    contentBlock()
                }
            }

            if (state.selectionMode.isActive) {
                LibrarySelectionActionBar(
                    selectedCount = state.selectionMode.selectedIds.size,
                    actions = state.selectionActions,
                    onAction = onSelectionAction,
                )
            }
        }

        if (!state.hideHopper && state.hopperVisible && categories.size > 1 && !state.selectionMode.isActive) {
            val hopperAlignment =
                when (state.hopperGravity) {
                    LibraryHopperGravity.START -> Alignment.CenterStart
                    LibraryHopperGravity.END -> Alignment.CenterEnd
                    LibraryHopperGravity.CENTER_BOTTOM -> Alignment.BottomCenter
                }
            CategoryHopper(
                categories = categories,
                selectedIndex = safeSelectedIndex,
                modifier =
                    Modifier
                        .align(hopperAlignment)
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                        .padding(bottom = if (state.hopperGravity == LibraryHopperGravity.CENTER_BOTTOM) 64.dp else 0.dp)
                        .navigationBarsPadding(),
                onSelect = onCategorySelected,
                onLongPress = onCategoryLongPress,
            )
        }
    }
}

@Composable
private fun CategoryCountPill(count: Int) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun GlobalSearchRow(
    query: String,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = stringResource(R.string.search_globally, query),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryCategoryPage(
    state: LibraryUiState,
    categoryIndex: Int,
    onItemClick: (MangaItemUi) -> Unit,
    onItemLongClick: (MangaItemUi) -> Unit,
    onStartReadingClick: ((MangaItemUi) -> Unit)?,
    onGlobalSearchClick: () -> Unit,
    onPageScrollStateChanged: (categoryIndex: Int, isAtTop: Boolean, isScrolling: Boolean) -> Unit,
) {
    val items = state.itemsFor(categoryIndex)
    val globalSearchQuery = state.globalSearchQuery
    if (items.isEmpty()) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (globalSearchQuery != null) {
                GlobalSearchRow(query = globalSearchQuery, onClick = onGlobalSearchClick)
            }
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text =
                        stringResource(
                            if (state.hasActiveFilters || globalSearchQuery != null) {
                                R.string.no_matches_for_filters_short
                            } else {
                                R.string.category_is_empty
                            },
                        ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }
        }
        return
    }

    val selectedIds = state.selectionMode.selectedIds
    val selectionActive = state.selectionMode.isActive

    if (state.displayMode == LibraryDisplayMode.LIST) {
        val listState = rememberLazyListState()
        LaunchedEffect(listState) {
            snapshotFlow {
                (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0) to
                    listState.isScrollInProgress
            }.collect { (atTop, scrolling) ->
                onPageScrollStateChanged(categoryIndex, atTop, scrolling)
            }
        }
        LaunchedEffect(state.scrollToTopToken) {
            if (state.scrollToTopToken > 0) listState.animateScrollToItem(0)
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        ) {
            if (globalSearchQuery != null) {
                item(key = "global-search", contentType = "library-global-search") {
                    GlobalSearchRow(query = globalSearchQuery, onClick = onGlobalSearchClick)
                }
            }
            itemsIndexed(
                items = items,
                key = { _, item -> item.id },
                contentType = { _, _ -> "library-list-item" },
            ) { index, item ->
                val shape =
                    RoundedCornerShape(
                        topStart = if (index == 0) 16.dp else 0.dp,
                        topEnd = if (index == 0) 16.dp else 0.dp,
                        bottomStart = if (index == items.lastIndex) 16.dp else 0.dp,
                        bottomEnd = if (index == items.lastIndex) 16.dp else 0.dp,
                    )
                LibraryMangaListItem(
                    item = item,
                    badgeConfig = state.badgeConfig,
                    outlineOnCovers = state.outlineOnCovers,
                    hideStartReadingButton = state.hideStartReadingButton,
                    selected = selectionActive && item.id in selectedIds,
                    shape = shape,
                    modifier = Modifier.animateItem(),
                    onClick = onItemClick,
                    onLongClick = onItemLongClick,
                    onStartReadingClick = onStartReadingClick,
                )
            }
        }
    } else if (state.useStaggeredGrid) {
        val staggeredState = rememberLazyStaggeredGridState()
        LaunchedEffect(staggeredState) {
            snapshotFlow {
                (staggeredState.firstVisibleItemIndex == 0 && staggeredState.firstVisibleItemScrollOffset == 0) to
                    staggeredState.isScrollInProgress
            }.collect { (atTop, scrolling) ->
                onPageScrollStateChanged(categoryIndex, atTop, scrolling)
            }
        }
        LaunchedEffect(state.scrollToTopToken) {
            if (state.scrollToTopToken > 0) staggeredState.animateScrollToItem(0)
        }
        LazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Adaptive(minSize = libraryGridMinCellSize(state.gridSize)),
            state = staggeredState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalItemSpacing = 8.dp,
        ) {
            if (globalSearchQuery != null) {
                item(
                    key = "global-search",
                    span = StaggeredGridItemSpan.FullLine,
                    contentType = "library-global-search",
                ) {
                    GlobalSearchRow(query = globalSearchQuery, onClick = onGlobalSearchClick)
                }
            }
            items(
                items = items,
                key = { it.id },
                contentType = { "library-staggered-grid-${state.displayMode.name}" },
            ) { item ->
                LibraryMangaGridItem(
                    item = item,
                    displayMode = state.displayMode,
                    badgeConfig = state.badgeConfig,
                    outlineOnCovers = state.outlineOnCovers,
                    hideStartReadingButton = state.hideStartReadingButton,
                    selected = selectionActive && item.id in selectedIds,
                    onClick = onItemClick,
                    onLongClick = onItemLongClick,
                    onStartReadingClick = onStartReadingClick,
                )
            }
        }
    } else {
        val gridState = rememberLazyGridState()
        LaunchedEffect(gridState) {
            snapshotFlow {
                (gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0) to
                    gridState.isScrollInProgress
            }.collect { (atTop, scrolling) ->
                onPageScrollStateChanged(categoryIndex, atTop, scrolling)
            }
        }
        LaunchedEffect(state.scrollToTopToken) {
            if (state.scrollToTopToken > 0) gridState.animateScrollToItem(0)
        }
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(minSize = libraryGridMinCellSize(state.gridSize)),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (globalSearchQuery != null) {
                item(
                    key = "global-search",
                    span = { GridItemSpan(maxLineSpan) },
                    contentType = "library-global-search",
                ) {
                    GlobalSearchRow(query = globalSearchQuery, onClick = onGlobalSearchClick)
                }
            }
            items(
                items = items,
                key = { it.id },
                contentType = { "library-grid-${state.displayMode.name}" },
            ) { item ->
                LibraryMangaGridItem(
                    item = item,
                    displayMode = state.displayMode,
                    badgeConfig = state.badgeConfig,
                    outlineOnCovers = state.outlineOnCovers,
                    hideStartReadingButton = state.hideStartReadingButton,
                    selected = selectionActive && item.id in selectedIds,
                    modifier = Modifier.animateItem(),
                    onClick = onItemClick,
                    onLongClick = onItemLongClick,
                    onStartReadingClick = onStartReadingClick,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CategoryHopper(
    categories: List<CategoryUi>,
    selectedIndex: Int,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit = {},
    onLongPress: (Int) -> Unit = {},
    visible: Boolean = true,
) {
    if (!visible || categories.isEmpty()) return
    val safeIndex = selectedIndex.coerceIn(0, categories.lastIndex)

    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        shadowElevation = 6.dp,
        modifier = modifier,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = 4.dp, horizontal = 2.dp),
        ) {
            IconButton(
                onClick = { onSelect((safeIndex - 1).coerceAtLeast(0)) },
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    Icons.Filled.KeyboardArrowUp,
                    contentDescription = stringResource(R.string.previous_title),
                    modifier = Modifier.size(22.dp),
                )
            }
            categories.forEachIndexed { index, category ->
                val selected = index == safeIndex
                Box(
                    modifier =
                        Modifier
                            .padding(vertical = 3.dp)
                            .size(width = 8.dp, height = if (selected) 20.dp else 8.dp)
                            .clip(RoundedCornerShape(50))
                            .background(
                                MaterialTheme.colorScheme.onPrimary.copy(
                                    alpha = if (selected) 1f else 0.45f,
                                ),
                            ).combinedClickable(
                                onClick = { onSelect(index) },
                                onLongClick = { onLongPress(index) },
                            ).semantics {
                                role = Role.Tab
                                contentDescription = category.name
                            },
                )
            }
            IconButton(
                onClick = { onSelect((safeIndex + 1).coerceAtMost(categories.lastIndex)) },
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    Icons.Filled.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.next_title),
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
fun LibrarySelectionActionBar(
    selectedCount: Int,
    actions: List<LibrarySelectionAction>,
    onAction: (LibrarySelectionAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 8.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Text(
                text = stringResource(R.string.selected_, selectedCount),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Spacer(Modifier.weight(1f))
            actions.forEach { action ->
                val description = stringResource(action.labelRes)
                IconButton(
                    onClick = { onAction(action) },
                    modifier = Modifier.semantics { contentDescription = description },
                ) {
                    Icon(
                        imageVector = action.icon(),
                        contentDescription = description,
                    )
                }
            }
        }
    }
}

private fun LibrarySelectionAction.icon(): ImageVector =
    when (this) {
        LibrarySelectionAction.DOWNLOAD_UNREAD -> Icons.Filled.Download
        LibrarySelectionAction.MARK_READ -> Icons.Filled.DoneAll
        LibrarySelectionAction.MARK_UNREAD -> Icons.Filled.Undo
        LibrarySelectionAction.MOVE_TO_CATEGORY -> Icons.Filled.Label
        LibrarySelectionAction.EDIT -> Icons.Filled.Edit
        LibrarySelectionAction.REMOVE -> Icons.Filled.Delete
    }

private fun libraryGridMinCellSize(gridSize: Float): Dp {
    val raw = 1.5f.pow(gridSize)
    val cellDp = ((raw * 4f).roundToInt() / 4f * 100f)
    return cellDp.dp.coerceIn(72.dp, 240.dp)
}

private fun fakeLibraryItems(
    startId: Long,
    count: Int,
): List<MangaItemUi> =
    (0 until count).map { offset ->
        val id = startId + offset
        MangaItemUi(
            id = id,
            title = "Series title $id",
            subtitle = "Author $id",
            coverModel = null,
            languageLabel = if (offset % 3 == 0) "en" else null,
            unreadCount = if (offset % 4 == 0) 0 else offset + 1,
            downloadCount = if (offset % 2 == 0) offset else null,
            downloadState =
                if (offset % 5 == 0) MangaDownloadState.DOWNLOADING else MangaDownloadState.NOT_DOWNLOADED,
        )
    }

private fun fakeLibraryState(
    displayMode: LibraryDisplayMode = LibraryDisplayMode.COMFORTABLE_GRID,
    selectionActive: Boolean = false,
): LibraryUiState =
    LibraryUiState(
        categories =
            listOf(
                CategoryUi(id = 0, name = "Default", total = 8, unread = 12),
                CategoryUi(id = 1, name = "Reading", total = 4, unread = 5),
            ),
        itemsByCategory =
            listOf(
                fakeLibraryItems(startId = 1, count = 8),
                fakeLibraryItems(startId = 101, count = 4),
            ),
        selectedCategoryIndex = 0,
        displayMode = displayMode,
        selectionMode =
            if (selectionActive) {
                LibrarySelectionState(isActive = true, selectedIds = setOf(1L, 3L))
            } else {
                LibrarySelectionState()
            },
        showCategoryNumberOfItems = true,
        badgeConfig =
            LibraryBadgeConfig(
                unreadBadgeType = 2,
                showDownloadBadge = true,
                showLanguageBadge = true,
                showSourceBadge = false,
            ),
    )

@Preview(name = "Library comfortable", widthDp = 360, heightDp = 640, showBackground = true)
@Composable
private fun LibraryScreenComfortablePreview() {
    AppComposeTheme {
        LibraryScreen(state = fakeLibraryState())
    }
}

@Preview(
    name = "Library compact selection (night)",
    widthDp = 360,
    heightDp = 640,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true,
)
@Composable
private fun LibraryScreenCompactSelectionNightPreview() {
    AppComposeTheme {
        LibraryScreen(
            state =
                fakeLibraryState(
                    displayMode = LibraryDisplayMode.COMPACT_GRID,
                    selectionActive = true,
                ),
        )
    }
}

@Preview(name = "Library list", widthDp = 360, heightDp = 640, showBackground = true)
@Composable
private fun LibraryScreenListPreview() {
    AppComposeTheme {
        LibraryScreen(state = fakeLibraryState(displayMode = LibraryDisplayMode.LIST))
    }
}
