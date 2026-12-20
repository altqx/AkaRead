package eu.kanade.tachiyomi.presentation.library

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.presentation.core.components.EmptyScreen
import eu.kanade.tachiyomi.presentation.core.components.ErrorScreen
import eu.kanade.tachiyomi.presentation.core.components.LoadingScreen
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import eu.kanade.tachiyomi.util.view.numberOfRowsForValue
import kotlin.math.roundToInt

private val CategoryTabRowFallbackHeight = 48.dp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onCategorySelected: (Int) -> Unit = {},
    onCategoryLongPress: (Int) -> Unit = {},
    onRefresh: () -> Unit = {},
    onRetry: () -> Unit = {},
    onItemClick: (MangaItemUi) -> Unit = {},
    onItemLongClick: (MangaItemUi) -> Unit = {},
    onStartReadingClick: ((MangaItemUi) -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER")
    onSelectionAction: (LibrarySelectionAction) -> Unit = {},
    onGlobalSearchClick: () -> Unit = {},
    onPageScrollStateChanged: (categoryIndex: Int, isAtTop: Boolean, isScrolling: Boolean) -> Unit =
        { _, _, _ -> },
    onScrollProgressChanged: (appBarProgress: Float, bottomBarProgress: Float) -> Unit = { _, _ -> },
) {
    val categories = state.categories
    val safeSelectedIndex =
        if (categories.isEmpty()) 0 else state.selectedCategoryIndex.coerceIn(0, categories.lastIndex)

    val pagerState =
        rememberPagerState(initialPage = safeSelectedIndex) {
            categories.size.coerceAtLeast(1)
        }
    val currentSelected by rememberUpdatedState(safeSelectedIndex)
    val currentCategoriesSize by rememberUpdatedState(categories.size)
    val currentOnCategorySelected by rememberUpdatedState(onCategorySelected)
    val currentOnScrollProgressChanged by rememberUpdatedState(onScrollProgressChanged)

    var hasSnappedInitial by remember { mutableStateOf(categories.isNotEmpty()) }
    var pendingTargetPage by remember { mutableStateOf<Int?>(null) }

    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val appBarScrollDistancePx = with(density) { 80.dp.toPx() }
    val bottomBarScrollDistancePx = with(density) { 72.dp.toPx() }
    var appBarScrollOffsetPx by remember { mutableFloatStateOf(0f) }
    var bottomBarScrollOffsetPx by remember { mutableFloatStateOf(0f) }

    val nestedScrollConnection =
        remember(appBarScrollDistancePx, bottomBarScrollDistancePx) {
            object : NestedScrollConnection {
                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    val dy = -consumed.y
                    if (dy != 0f) {
                        appBarScrollOffsetPx = (appBarScrollOffsetPx + dy).coerceIn(0f, appBarScrollDistancePx)
                        bottomBarScrollOffsetPx = (bottomBarScrollOffsetPx + dy).coerceIn(0f, bottomBarScrollDistancePx)
                        currentOnScrollProgressChanged(
                            appBarScrollOffsetPx / appBarScrollDistancePx,
                            bottomBarScrollOffsetPx / bottomBarScrollDistancePx,
                        )
                    }
                    return Offset.Zero
                }
            }
        }

    LaunchedEffect(safeSelectedIndex, categories.size) {
        if (categories.isEmpty()) return@LaunchedEffect
        if (!hasSnappedInitial) {
            hasSnappedInitial = true
            pendingTargetPage = safeSelectedIndex
            try {
                if (pagerState.currentPage != safeSelectedIndex) {
                    pagerState.scrollToPage(safeSelectedIndex)
                }
            } finally {
                pendingTargetPage = null
            }
            return@LaunchedEffect
        }
        if (pagerState.currentPage != safeSelectedIndex) {
            pendingTargetPage = safeSelectedIndex
            try {
                pagerState.animateScrollToPage(safeSelectedIndex)
            } finally {
                pendingTargetPage = null
            }
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            if (!hasSnappedInitial || currentCategoriesSize == 0) return@collect
            val pending = pendingTargetPage
            if (pending != null && page != pending) return@collect
            if (page != currentSelected) {
                appBarScrollOffsetPx = 0f
                bottomBarScrollOffsetPx = 0f
                currentOnScrollProgressChanged(0f, 0f)
                currentOnCategorySelected(page)
            }
        }
    }

    val topPadding = contentPadding.calculateTopPadding()
    val bottomPadding = contentPadding.calculateBottomPadding()
    val startPadding = contentPadding.calculateStartPadding(layoutDirection)
    val endPadding = contentPadding.calculateEndPadding(layoutDirection)
    val showTabs = categories.size > 1
    var tabRowHeightPx by remember { mutableIntStateOf(0) }
    val tabRowHeight =
        if (!showTabs) {
            0.dp
        } else if (tabRowHeightPx > 0) {
            with(density) { tabRowHeightPx.toDp() }
        } else {
            CategoryTabRowFallbackHeight
        }
    val hopperShown = !state.hideHopper && state.hopperVisible && categories.size > 1 && !state.selectionMode.isActive
    val listContentPadding =
        PaddingValues(
            start = startPadding,
            top = topPadding + tabRowHeight,
            end = endPadding,
            bottom =
                bottomPadding +
                    if (hopperShown && state.hopperGravity == LibraryHopperGravity.CENTER_BOTTOM) {
                        64.dp
                    } else {
                        0.dp
                    },
        )
    val handlePageScrollStateChanged: (Int, Boolean, Boolean) -> Unit = { categoryIndex, isAtTop, isScrolling ->
        if (categoryIndex == currentSelected && isAtTop) {
            if (appBarScrollOffsetPx != 0f || bottomBarScrollOffsetPx != 0f) {
                appBarScrollOffsetPx = 0f
                bottomBarScrollOffsetPx = 0f
                currentOnScrollProgressChanged(0f, 0f)
            }
        }
        onPageScrollStateChanged(categoryIndex, isAtTop, isScrolling)
    }
    val handleTabClick: (Int) -> Unit = { index ->
        appBarScrollOffsetPx = 0f
        bottomBarScrollOffsetPx = 0f
        currentOnScrollProgressChanged(0f, 0f)
        onCategorySelected(index)
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize(),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .nestedScroll(nestedScrollConnection),
        ) {
            val contentBlock: @Composable () -> Unit = {
                val hasSearchQuery = !state.globalSearchQuery.isNullOrBlank()
                when {
                    state.errorMessage != null && !state.hasAnyItems ->
                        ErrorScreen(
                            message = state.errorMessage,
                            onRetry = onRetry,
                            modifier = Modifier.fillMaxSize().padding(listContentPadding),
                        )
                    state.isLoading && state.itemsByCategory.isEmpty() ->
                        LoadingScreen(modifier = Modifier.fillMaxSize().padding(listContentPadding))
                    (categories.isEmpty() || !state.hasAnyItems) && (state.hasActiveFilters || hasSearchQuery) ->
                        Column(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .padding(listContentPadding)
                                    .padding(horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.SearchOff,
                                contentDescription = null,
                                modifier = Modifier.size(64.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text =
                                    stringResource(
                                        if (hasSearchQuery) {
                                            R.string.no_results_found
                                        } else {
                                            R.string.no_matches_for_filters_short
                                        },
                                    ),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                            )
                            if (hasSearchQuery) {
                                Spacer(modifier = Modifier.height(16.dp))
                                FilledTonalButton(onClick = onGlobalSearchClick) {
                                    Icon(
                                        imageVector = Icons.Filled.Search,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text(
                                        text = stringResource(R.string.search_globally, state.globalSearchQuery.orEmpty()),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    categories.isEmpty() || !state.hasAnyItems ->
                        EmptyScreen(
                            title = stringResource(R.string.library_is_empty_add_from_browse),
                            modifier = Modifier.fillMaxSize().padding(listContentPadding),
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
                                contentPadding = listContentPadding,
                                onItemClick = onItemClick,
                                onItemLongClick = onItemLongClick,
                                onStartReadingClick = onStartReadingClick,
                                onGlobalSearchClick = onGlobalSearchClick,
                                onPageScrollStateChanged = handlePageScrollStateChanged,
                            )
                        }
                    }
                }
            }

            if (state.refreshEnabled) {
                val pullToRefreshState = rememberPullToRefreshState()
                PullToRefreshBox(
                    isRefreshing = state.isRefreshing,
                    onRefresh = onRefresh,
                    state = pullToRefreshState,
                    modifier = Modifier.fillMaxSize(),
                    indicator = {
                        PullToRefreshDefaults.Indicator(
                            state = pullToRefreshState,
                            isRefreshing = state.isRefreshing,
                            modifier =
                                Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = topPadding + tabRowHeight),
                        )
                    },
                ) {
                    contentBlock()
                }
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    contentBlock()
                }
            }

            if (showTabs) {
                PrimaryScrollableTabRow(
                    selectedTabIndex = safeSelectedIndex,
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    modifier =
                        Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(top = topPadding)
                            .onSizeChanged { tabRowHeightPx = it.height },
                    edgePadding = 12.dp,
                ) {
                    categories.forEachIndexed { index, category ->
                        Tab(
                            selected = index == safeSelectedIndex,
                            onClick = { handleTabClick(index) },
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

            val hopperAlignment =
                when (state.hopperGravity) {
                    LibraryHopperGravity.START -> Alignment.CenterStart
                    LibraryHopperGravity.END -> Alignment.CenterEnd
                    LibraryHopperGravity.CENTER_BOTTOM -> Alignment.BottomCenter
                }
            AnimatedVisibility(
                visible = hopperShown,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier =
                    Modifier
                        .align(hopperAlignment)
                        .padding(
                            start = startPadding + 12.dp,
                            end = endPadding + 12.dp,
                            top = 12.dp,
                            bottom =
                                if (state.hopperGravity == LibraryHopperGravity.CENTER_BOTTOM) {
                                    bottomPadding + 12.dp
                                } else {
                                    12.dp
                                },
                        ),
            ) {
                CategoryHopper(
                    categories = categories,
                    selectedIndex = safeSelectedIndex,
                    onSelect = handleTabClick,
                    onLongPress = onCategoryLongPress,
                )
            }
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
    contentPadding: PaddingValues,
    onItemClick: (MangaItemUi) -> Unit,
    onItemLongClick: (MangaItemUi) -> Unit,
    onStartReadingClick: ((MangaItemUi) -> Unit)?,
    onGlobalSearchClick: () -> Unit,
    onPageScrollStateChanged: (categoryIndex: Int, isAtTop: Boolean, isScrolling: Boolean) -> Unit,
) {
    val items = state.itemsFor(categoryIndex)
    val globalSearchQuery = state.globalSearchQuery
    val layoutDirection = LocalLayoutDirection.current
    val baseStart = contentPadding.calculateStartPadding(layoutDirection)
    val baseEnd = contentPadding.calculateEndPadding(layoutDirection)
    val baseTop = contentPadding.calculateTopPadding()
    val baseBottom = contentPadding.calculateBottomPadding()

    if (items.isEmpty()) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(contentPadding),
        ) {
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
            contentPadding =
                PaddingValues(
                    start = baseStart + 10.dp,
                    top = baseTop + 6.dp,
                    end = baseEnd + 10.dp,
                    bottom = baseBottom + 8.dp,
                ),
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
    } else {
        val density = LocalDensity.current
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val widthPx = with(density) { (maxWidth - baseStart - baseEnd).roundToPx() }.coerceAtLeast(1)
            val rawSliderValue = ((state.gridSize + 0.5f) * 2f).roundToInt().toFloat()
            val columns = widthPx.numberOfRowsForValue(rawSliderValue)
            val gridContentPadding =
                PaddingValues(
                    start = baseStart + 6.dp,
                    top = baseTop + 8.dp,
                    end = baseEnd + 6.dp,
                    bottom = baseBottom + 10.dp,
                )

            if (state.useStaggeredGrid) {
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
                    columns = StaggeredGridCells.Fixed(columns),
                    state = staggeredState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = gridContentPadding,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                            staggered = true,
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
                    columns = GridCells.Fixed(columns),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = gridContentPadding,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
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
    val activeCategory = categories[safeIndex]

    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 6.dp,
        tonalElevation = 2.dp,
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.height(48.dp),
        ) {
            IconButton(
                onClick = { onSelect((safeIndex - 1).coerceAtLeast(0)) },
                enabled = safeIndex > 0,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.previous),
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .widthIn(min = 64.dp, max = 180.dp)
                        .height(48.dp)
                        .combinedClickable(
                            onClick = { onSelect((safeIndex + 1) % categories.size) },
                            onLongClick = { onLongPress(safeIndex) },
                        ).padding(horizontal = 4.dp)
                        .semantics {
                            role = Role.Tab
                            contentDescription = activeCategory.name
                        },
            ) {
                Text(
                    text = activeCategory.name,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = { onSelect((safeIndex + 1).coerceAtMost(categories.lastIndex)) },
                enabled = safeIndex < categories.lastIndex,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.next),
                )
            }
        }
    }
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
