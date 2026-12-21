package app.akaread.presentation.library

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeState
import app.akaread.R
import app.akaread.presentation.browse.computeFlingTargetAppBarProgress
import app.akaread.presentation.browse.computeNextAppBarProgress
import app.akaread.presentation.browse.scrollOffsetFromTopPx
import app.akaread.presentation.core.components.BulkActionBar
import app.akaread.presentation.core.components.BulkActionDropdownItem
import app.akaread.presentation.core.components.BulkActionItem
import app.akaread.presentation.core.components.EmptyScreen
import app.akaread.presentation.core.components.ErrorScreen
import app.akaread.presentation.core.components.ExpressivePillTabRow
import app.akaread.presentation.core.components.ExpressiveTabItem
import app.akaread.presentation.core.components.IndexingDownloadsBanner
import app.akaread.presentation.core.components.LoadingScreen
import app.akaread.ui.base.BulkDownloadOption
import app.akaread.ui.library.LibraryGridColumns
import app.akaread.ui.main.compose.LocalBlurBarsEnabled
import app.akaread.ui.main.compose.MainShellState
import app.akaread.ui.main.compose.blurBarBackground
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.view.numberOfRowsForValue
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.roundToInt

private val CategoryTabRowFallbackHeight = 48.dp
private const val CONTINUOUS_SCROLL_KEY = -1
private const val CONTENT_TYPE_GLOBAL_SEARCH = "library-global-search"
private const val CONTENT_TYPE_CATEGORY_HEADER = "library-category-header"
private const val CONTENT_TYPE_LIST_ITEM = "library-list-item"
private const val CONTENT_TYPE_GRID_COMFORTABLE = "library-grid-COMFORTABLE_GRID"
private const val CONTENT_TYPE_GRID_COMPACT = "library-grid-COMPACT_GRID"
private const val CONTENT_TYPE_GRID_COVER_ONLY = "library-grid-COVER_ONLY_GRID"
private const val CONTENT_TYPE_STAGGERED_COMFORTABLE = "library-staggered-COMFORTABLE_GRID"
private const val CONTENT_TYPE_STAGGERED_COMPACT = "library-staggered-COMPACT_GRID"
private const val CONTENT_TYPE_STAGGERED_COVER_ONLY = "library-staggered-COVER_ONLY_GRID"

private fun gridContentType(displayMode: LibraryDisplayMode): String =
    when (displayMode) {
        LibraryDisplayMode.COMFORTABLE_GRID -> CONTENT_TYPE_GRID_COMFORTABLE
        LibraryDisplayMode.COMPACT_GRID -> CONTENT_TYPE_GRID_COMPACT
        LibraryDisplayMode.COVER_ONLY_GRID -> CONTENT_TYPE_GRID_COVER_ONLY
        LibraryDisplayMode.LIST -> CONTENT_TYPE_LIST_ITEM
    }

private fun staggeredContentType(displayMode: LibraryDisplayMode): String =
    when (displayMode) {
        LibraryDisplayMode.COMFORTABLE_GRID -> CONTENT_TYPE_STAGGERED_COMFORTABLE
        LibraryDisplayMode.COMPACT_GRID -> CONTENT_TYPE_STAGGERED_COMPACT
        LibraryDisplayMode.COVER_ONLY_GRID -> CONTENT_TYPE_STAGGERED_COVER_ONLY
        LibraryDisplayMode.LIST -> CONTENT_TYPE_LIST_ITEM
    }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class, ExperimentalHazeApi::class)
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    modifier: Modifier = Modifier,
    groupType: Int = 0,
    mainShellState: MainShellState? = null,
    hopperVisible: Boolean = state.hopperVisible,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    collapsibleBottomBarHeight: Dp? = null,
    snackbarBottomOffset: Dp = 0.dp,
    onCategorySelected: (Int) -> Unit = {},
    onVisibleCategoryChanged: (Int) -> Unit = {},
    onCategoryLongPress: (Int) -> Unit = {},
    onCategoryToggleCollapse: (categoryId: Int) -> Unit = {},
    onCategorySortClick: (categoryId: Int) -> Unit = {},
    onCategoryShuffleClick: (categoryId: Int) -> Unit = {},
    onCategoryRefreshClick: (categoryId: Int) -> Unit = {},
    onCategorySelectAllClick: (categoryId: Int) -> Unit = {},
    onCategoryManageClick: (categoryId: Int) -> Unit = {},
    onRefresh: () -> Unit = {},
    onRetry: () -> Unit = {},
    onItemClick: (MangaItemUi) -> Unit = {},
    onItemLongClick: (MangaItemUi) -> Unit = {},
    onStartReadingClick: ((MangaItemUi) -> Unit)? = null,
    onSelectionAction: (LibrarySelectionAction) -> Unit = {},
    onDownloadOptionSelected: (BulkDownloadOption) -> Unit = {},
    onGlobalSearchClick: () -> Unit = {},
    onPageScrollStateChanged: (categoryIndex: Int, isAtTop: Boolean, isScrolling: Boolean) -> Unit =
        { _, _, _ -> },
    onScrollProgressChanged: (appBarProgress: Float, bottomBarProgress: Float) -> Unit = { _, _ -> },
    appBarRangePxProvider: (() -> Float)? = null,
    twoStageAppBarProvider: (() -> Boolean)? = null,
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
    val currentUseCategoryTabs by rememberUpdatedState(state.useCategoryTabs)
    val currentOnCategorySelected by rememberUpdatedState(onCategorySelected)
    val currentOnVisibleCategoryChanged by rememberUpdatedState(onVisibleCategoryChanged)
    val currentOnScrollProgressChanged by rememberUpdatedState(onScrollProgressChanged)
    val currentAppBarRangeProvider by rememberUpdatedState(appBarRangePxProvider)
    val currentTwoStageAppBarProvider by rememberUpdatedState(twoStageAppBarProvider)
    val scrollOffsetProviders = remember { mutableMapOf<Int, () -> Int>() }
    val activeScrollOffsetFromTopPx: () -> Int = {
        val provider =
            if (currentUseCategoryTabs) {
                scrollOffsetProviders[pagerState.currentPage]
            } else {
                scrollOffsetProviders[CONTINUOUS_SCROLL_KEY]
            }
        provider?.invoke() ?: 0
    }

    var hasSnappedInitial by remember { mutableStateOf(categories.isNotEmpty()) }
    var pendingTargetPage by remember { mutableStateOf<Int?>(null) }
    var continuousSelectedIndex by remember { mutableIntStateOf(safeSelectedIndex) }
    var pendingScrollCategoryIndex by remember { mutableIntStateOf(safeSelectedIndex) }
    var pendingScrollToken by remember { mutableIntStateOf(0) }

    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val coroutineScope = rememberCoroutineScope()
    val defaultAppBarScrollDistancePx = with(density) { 220.dp.toPx() }
    val bottomBarScrollDistancePx = with(density) { 80.dp.toPx() }
    var appBarScrollProgress by remember { mutableFloatStateOf(0f) }
    var bottomBarScrollOffsetPx by remember { mutableFloatStateOf(0f) }

    val resolveAppBarRangePx = {
        val measured = currentAppBarRangeProvider?.invoke() ?: 0f
        if (measured > 1f) measured else defaultAppBarScrollDistancePx
    }

    val barScrollAnimator =
        remember(bottomBarScrollDistancePx, coroutineScope) {
            object {
                var snapJob: Job? = null
                var snapToken: Int = 0
                var resettingToZero: Boolean = false

                fun cancel() {
                    snapToken++
                    snapJob?.cancel()
                    snapJob = null
                    resettingToZero = false
                }

                fun snapTo(
                    targetAppBar: Float,
                    targetBottomBar: Float,
                ) {
                    val startAppBar = appBarScrollProgress.coerceIn(0f, 1f)
                    val startBottomBar = (bottomBarScrollOffsetPx / bottomBarScrollDistancePx).coerceIn(0f, 1f)
                    val snapAppBar = kotlin.math.abs(startAppBar - targetAppBar) > 0.01f
                    val snapBottomBar = kotlin.math.abs(startBottomBar - targetBottomBar) > 0.01f
                    if (!snapAppBar && !snapBottomBar) {
                        cancel()
                        return
                    }
                    val toZero = targetAppBar == 0f && targetBottomBar == 0f
                    if (toZero && resettingToZero && snapJob?.isActive == true) return
                    val token = ++snapToken
                    snapJob?.cancel()
                    resettingToZero = toZero
                    snapJob =
                        coroutineScope.launch {
                            try {
                                if (snapAppBar) {
                                    launch {
                                        animate(
                                            initialValue = startAppBar,
                                            targetValue = targetAppBar,
                                            animationSpec = tween(durationMillis = 180),
                                        ) { value, _ ->
                                            appBarScrollProgress = value
                                            currentOnScrollProgressChanged(
                                                value,
                                                (bottomBarScrollOffsetPx / bottomBarScrollDistancePx).coerceIn(0f, 1f),
                                            )
                                        }
                                    }
                                }
                                if (snapBottomBar) {
                                    launch {
                                        animate(
                                            initialValue = startBottomBar,
                                            targetValue = targetBottomBar,
                                            animationSpec = tween(durationMillis = 180),
                                        ) { value, _ ->
                                            bottomBarScrollOffsetPx = value * bottomBarScrollDistancePx
                                            currentOnScrollProgressChanged(
                                                appBarScrollProgress.coerceIn(0f, 1f),
                                                value,
                                            )
                                        }
                                    }
                                }
                            } finally {
                                if (snapToken == token) {
                                    snapJob = null
                                    resettingToZero = false
                                }
                            }
                        }
                }
            }
        }

    val nestedScrollConnection =
        remember(bottomBarScrollDistancePx, barScrollAnimator) {
            object : NestedScrollConnection {
                override fun onPreScroll(
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (available.y != 0f) {
                        barScrollAnimator.cancel()
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    val dy = -consumed.y
                    if (dy != 0f) {
                        barScrollAnimator.cancel()
                        val appBarRangePx = resolveAppBarRangePx()
                        val twoStage = currentTwoStageAppBarProvider?.invoke() == true
                        val topOffsetPx = activeScrollOffsetFromTopPx()
                        appBarScrollProgress =
                            computeNextAppBarProgress(
                                currentProgress = appBarScrollProgress,
                                deltaPx = dy,
                                appBarRangePx = appBarRangePx,
                                twoStage = twoStage,
                                scrollOffsetFromTopPx = topOffsetPx,
                            )
                        bottomBarScrollOffsetPx = (bottomBarScrollOffsetPx + dy).coerceIn(0f, bottomBarScrollDistancePx)
                        currentOnScrollProgressChanged(
                            appBarScrollProgress,
                            bottomBarScrollOffsetPx / bottomBarScrollDistancePx,
                        )
                    } else if (available.y > 0f && (appBarScrollProgress != 0f || bottomBarScrollOffsetPx != 0f)) {
                        if (activeScrollOffsetFromTopPx() <= 0) {
                            barScrollAnimator.cancel()
                            val appBarRangePx = resolveAppBarRangePx()
                            appBarScrollProgress = (appBarScrollProgress - available.y / appBarRangePx).coerceIn(0f, 1f)
                            bottomBarScrollOffsetPx =
                                (bottomBarScrollOffsetPx - available.y).coerceIn(0f, bottomBarScrollDistancePx)
                            currentOnScrollProgressChanged(
                                appBarScrollProgress,
                                bottomBarScrollOffsetPx / bottomBarScrollDistancePx,
                            )
                        }
                    }
                    return Offset.Zero
                }

                override suspend fun onPostFling(
                    consumed: Velocity,
                    available: Velocity,
                ): Velocity {
                    val startAppBar = appBarScrollProgress.coerceIn(0f, 1f)
                    val startBottomBar = (bottomBarScrollOffsetPx / bottomBarScrollDistancePx).coerceIn(0f, 1f)
                    val twoStage = currentTwoStageAppBarProvider?.invoke() == true
                    val appBarRangePx = resolveAppBarRangePx()
                    val topOffsetPx = activeScrollOffsetFromTopPx()
                    val targetAppBar =
                        computeFlingTargetAppBarProgress(
                            currentProgress = startAppBar,
                            appBarRangePx = appBarRangePx,
                            twoStage = twoStage,
                            scrollOffsetFromTopPx = topOffsetPx,
                        )
                    val snapAppBar = kotlin.math.abs(startAppBar - targetAppBar) > 0.01f
                    val targetBottomBar =
                        if (topOffsetPx <= 0) {
                            0f
                        } else if (startBottomBar in 0.01f..0.99f) {
                            if (startBottomBar >= 0.5f) 1f else 0f
                        } else {
                            startBottomBar
                        }
                    val snapBottomBar = kotlin.math.abs(startBottomBar - targetBottomBar) > 0.01f
                    if (!snapAppBar && !snapBottomBar) return Velocity.Zero

                    barScrollAnimator.snapTo(targetAppBar, targetBottomBar)
                    return Velocity.Zero
                }
            }
        }

    LaunchedEffect(
        groupType,
        state.useCategoryTabs,
        state.displayMode,
        state.useStaggeredGrid,
        categories.size,
        state.isLoading,
    ) {
        barScrollAnimator.cancel()
        appBarScrollProgress = 0f
        bottomBarScrollOffsetPx = 0f
        currentOnScrollProgressChanged(0f, 0f)
        mainShellState?.requestBlurRefresh()
        withFrameNanos { }
        mainShellState?.requestBlurRefresh()
        delay(180L)
        mainShellState?.requestBlurRefresh()
    }

    LaunchedEffect(state.useCategoryTabs, categories.size) {
        if (!state.useCategoryTabs) {
            continuousSelectedIndex = safeSelectedIndex
            hasSnappedInitial = false
        }
    }

    LaunchedEffect(safeSelectedIndex, categories.size, state.useCategoryTabs) {
        if (!state.useCategoryTabs || categories.isEmpty()) return@LaunchedEffect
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

    LaunchedEffect(pagerState, state.useCategoryTabs) {
        if (!state.useCategoryTabs) return@LaunchedEffect
        snapshotFlow { pagerState.settledPage }.collect { page ->
            if (!hasSnappedInitial || currentCategoriesSize == 0) return@collect
            val pending = pendingTargetPage
            if (pending != null && page != pending) return@collect
            if (page != currentSelected) {
                barScrollAnimator.snapTo(0f, 0f)
                currentOnCategorySelected(page)
            }
        }
    }

    val topPadding = contentPadding.calculateTopPadding()
    val bottomPadding = contentPadding.calculateBottomPadding()
    val startPadding = contentPadding.calculateStartPadding(layoutDirection)
    val endPadding = contentPadding.calculateEndPadding(layoutDirection)
    val showTabs = state.useCategoryTabs && categories.size > 1
    var tabRowHeightPx by remember { mutableIntStateOf(0) }
    val tabRowHeight =
        if (!showTabs) {
            0.dp
        } else if (tabRowHeightPx > 0) {
            with(density) { tabRowHeightPx.toDp() }
        } else {
            CategoryTabRowFallbackHeight
        }
    var isFastScrolling by remember { mutableStateOf(false) }
    val hopperShown =
        !state.useCategoryTabs &&
            !state.hideHopper &&
            hopperVisible &&
            !isFastScrolling &&
            categories.size > 1 &&
            !state.selectionMode.isActive
    val activeCategoryIndex =
        if (state.useCategoryTabs) {
            safeSelectedIndex
        } else {
            continuousSelectedIndex.coerceIn(0, (categories.size - 1).coerceAtLeast(0))
        }
    val listContentPadding =
        PaddingValues(
            start = startPadding,
            top = topPadding + tabRowHeight,
            end = endPadding,
            bottom = bottomPadding + if (state.selectionMode.isActive) 80.dp else 0.dp,
        )
    val handlePageScrollStateChanged: (Int, Boolean, Boolean) -> Unit = { categoryIndex, isAtTop, isScrolling ->
        if ((!state.useCategoryTabs || categoryIndex == currentSelected) && isAtTop && !isScrolling) {
            if (appBarScrollProgress != 0f || bottomBarScrollOffsetPx != 0f) {
                barScrollAnimator.snapTo(0f, 0f)
            }
        }
        onPageScrollStateChanged(categoryIndex, isAtTop, isScrolling)
    }
    val handleVisibleCategoryChanged: (Int) -> Unit = { index ->
        if (index in categories.indices && index != continuousSelectedIndex) {
            continuousSelectedIndex = index
            currentOnVisibleCategoryChanged(index)
        }
    }
    val handleTabClick: (Int) -> Unit = { index ->
        if (state.useCategoryTabs) {
            barScrollAnimator.snapTo(0f, 0f)
            onCategorySelected(index)
        } else {
            if (index == 0) {
                barScrollAnimator.snapTo(0f, 0f)
            }
            continuousSelectedIndex = index
            pendingScrollCategoryIndex = index
            pendingScrollToken++
            onCategorySelected(index)
        }
    }

    val libraryBlurState: HazeState? = null
    val blurBarsEnabled = LocalBlurBarsEnabled.current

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
                    state.useCategoryTabs -> {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize(),
                            beyondViewportPageCount = 1,
                            key = { page -> "${groupType}_${categories.getOrNull(page)?.id ?: page}" },
                        ) { page ->
                            LibraryCategoryPage(
                                state = state,
                                groupType = groupType,
                                categoryIndex = page,
                                contentPadding = listContentPadding,
                                scrollOffsetProviders = scrollOffsetProviders,
                                onItemClick = onItemClick,
                                onItemLongClick = onItemLongClick,
                                onStartReadingClick = onStartReadingClick,
                                onGlobalSearchClick = onGlobalSearchClick,
                                onPageScrollStateChanged = handlePageScrollStateChanged,
                                onFastScrollDraggingChanged = { isFastScrolling = it },
                                blurState = libraryBlurState,
                            )
                        }
                    }
                    else -> {
                        LibraryContinuousContent(
                            state = state,
                            groupType = groupType,
                            contentPadding = listContentPadding,
                            scrollOffsetProviders = scrollOffsetProviders,
                            scrollToCategoryIndex = pendingScrollCategoryIndex,
                            scrollToCategoryToken = pendingScrollToken,
                            onVisibleCategoryChanged = handleVisibleCategoryChanged,
                            onCategoryToggleCollapse = onCategoryToggleCollapse,
                            onCategorySortClick = onCategorySortClick,
                            onCategoryShuffleClick = onCategoryShuffleClick,
                            onCategoryRefreshClick = onCategoryRefreshClick,
                            onCategorySelectAllClick = onCategorySelectAllClick,
                            onCategoryManageClick = onCategoryManageClick,
                            onItemClick = onItemClick,
                            onItemLongClick = onItemLongClick,
                            onStartReadingClick = onStartReadingClick,
                            onGlobalSearchClick = onGlobalSearchClick,
                            onPageScrollStateChanged = handlePageScrollStateChanged,
                            onFastScrollDraggingChanged = { isFastScrolling = it },
                            blurState = libraryBlurState,
                        )
                    }
                }
            }

            val statusBarTopPx = WindowInsets.statusBars.getTop(density)
            val topPaddingPx = with(density) { topPadding.toPx() }
            val collapsibleHeaderPx = (topPaddingPx - statusBarTopPx).coerceAtLeast(0f)
            val visibleTabRowPx =
                if (!showTabs) {
                    0
                } else if (tabRowHeightPx > 0) {
                    tabRowHeightPx
                } else {
                    with(density) { CategoryTabRowFallbackHeight.roundToPx() }
                }
            val indicatorTopOverlapPx = with(density) { 24.dp.roundToPx() }

            if (state.refreshEnabled) {
                val pullToRefreshState = rememberPullToRefreshState()
                PullToRefreshBox(
                    isRefreshing = state.isRefreshing,
                    onRefresh = onRefresh,
                    state = pullToRefreshState,
                    modifier = Modifier.fillMaxSize(),
                    indicator = {
                        PullToRefreshDefaults.LoadingIndicator(
                            state = pullToRefreshState,
                            isRefreshing = state.isRefreshing,
                            modifier =
                                Modifier
                                    .align(Alignment.TopCenter)
                                    .offset {
                                        val shell = mainShellState
                                        val shellBottomPx =
                                            if (shell != null && shell.visibleTopBarBottomPx > 0) {
                                                val baseBottom = shell.visibleTopBarBottomPx
                                                val canHide =
                                                    !shell.actionModeActive &&
                                                        shell.appBarVisible &&
                                                        !shell.searchActive &&
                                                        shell.appBarContainerColor == null &&
                                                        !shell.isTablet
                                                if (!canHide || baseBottom <= shell.statusBarHeightPx) {
                                                    baseBottom
                                                } else {
                                                    val p = shell.appBarScrollProgress.coerceIn(0f, 1f)
                                                    val hideProgress =
                                                        if (shell.hasMorphingHeader) {
                                                            ((p - 0.5f) / 0.5f).coerceIn(0f, 1f)
                                                        } else {
                                                            p
                                                        }
                                                    shell.statusBarHeightPx +
                                                        ((baseBottom - shell.statusBarHeightPx) * (1f - hideProgress)).roundToInt()
                                                }
                                            } else {
                                                (topPaddingPx - collapsibleHeaderPx * appBarScrollProgress).roundToInt()
                                            }
                                        val visibleHeaderBottomPx =
                                            if (showTabs) {
                                                val tabBottomPx =
                                                    (topPaddingPx - collapsibleHeaderPx * appBarScrollProgress).roundToInt() +
                                                        visibleTabRowPx
                                                maxOf(shellBottomPx, tabBottomPx)
                                            } else {
                                                shellBottomPx
                                            }
                                        IntOffset(0, (visibleHeaderBottomPx - indicatorTopOverlapPx).coerceAtLeast(0))
                                    },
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
                val tabItems =
                    remember(categories, state.showCategoryNumberOfItems) {
                        categories.map { category ->
                            ExpressiveTabItem(
                                label = category.name,
                                badgeCount = if (state.showCategoryNumberOfItems) category.total else 0,
                            )
                        }
                    }
                val hairlineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                Surface(
                    color =
                        when {
                            libraryBlurState != null -> Color.Transparent
                            blurBarsEnabled -> MaterialTheme.colorScheme.surface.copy(alpha = 0.84f)
                            else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
                        },
                    modifier =
                        Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(top = topPadding)
                            .graphicsLayer { translationY = -collapsibleHeaderPx * appBarScrollProgress }
                            .blurBarBackground(
                                libraryBlurState,
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.74f),
                            ).drawBehind {
                                if (blurBarsEnabled) {
                                    val strokePx = 0.5.dp.toPx()
                                    drawLine(
                                        color = hairlineColor,
                                        start = Offset(0f, size.height - strokePx / 2f),
                                        end = Offset(size.width, size.height - strokePx / 2f),
                                        strokeWidth = strokePx,
                                    )
                                }
                            }.onSizeChanged { tabRowHeightPx = it.height },
                ) {
                    ExpressivePillTabRow(
                        tabs = tabItems,
                        selectedIndex = safeSelectedIndex,
                        onTabSelected = handleTabClick,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            IndexingDownloadsBanner(
                visible = state.isIndexingDownloads && state.badgeConfig.showDownloadBadge,
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = topPadding + tabRowHeight + 4.dp),
            )

            val navBarBottomDp = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
            val resolvedCollapsibleBottomBarHeight =
                collapsibleBottomBarHeight ?: (bottomPadding - navBarBottomDp).coerceAtLeast(0.dp)
            val hopperBottomBarScrollDistancePx = with(density) { resolvedCollapsibleBottomBarHeight.toPx() }
            val animatedHopperBottomPadding by animateDpAsState(
                targetValue = bottomPadding + 16.dp + snackbarBottomOffset,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "hopperBottomPadding",
            )
            val isLeftHopper = state.hopperGravity == LibraryHopperGravity.START
            val hopperAlignment = if (isLeftHopper) Alignment.BottomStart else Alignment.BottomEnd
            AnimatedVisibility(
                visible = hopperShown,
                enter = fadeIn() + slideInHorizontally { if (isLeftHopper) -it / 2 else it / 2 },
                exit = fadeOut() + slideOutHorizontally { if (isLeftHopper) -it / 2 else it / 2 },
                modifier =
                    Modifier
                        .align(hopperAlignment)
                        .graphicsLayer {
                            translationY =
                                (bottomBarScrollOffsetPx / bottomBarScrollDistancePx).coerceIn(0f, 1f) *
                                    hopperBottomBarScrollDistancePx
                        }
                        .padding(
                            start = startPadding + 14.dp,
                            end = endPadding + 14.dp,
                            bottom = animatedHopperBottomPadding,
                        ),
            ) {
                CategoryHopper(
                    categories = categories,
                    selectedIndex = activeCategoryIndex,
                    blurState = libraryBlurState,
                    onSelect = handleTabClick,
                    onLongPress = onCategoryLongPress,
                )
            }

            val selectionActions =
                remember(state.selectionActions, state.categories.size) {
                    buildList {
                        if (LibrarySelectionAction.DOWNLOAD_UNREAD in state.selectionActions) {
                            add(
                                BulkActionItem(
                                    id = LibrarySelectionAction.DOWNLOAD_UNREAD.name,
                                    iconRes = R.drawable.ic_file_download_24dp,
                                    labelRes = R.string.download,
                                    dropdownItems =
                                        listOf(
                                            BulkActionDropdownItem(BulkDownloadOption.NEXT_1.name, R.string.download_next_1),
                                            BulkActionDropdownItem(BulkDownloadOption.NEXT_5.name, R.string.download_next_5),
                                            BulkActionDropdownItem(BulkDownloadOption.NEXT_10.name, R.string.download_next_10),
                                            BulkActionDropdownItem(BulkDownloadOption.NEXT_25.name, R.string.download_next_25),
                                            BulkActionDropdownItem(BulkDownloadOption.UNREAD.name, R.string.all_unread_chapters),
                                            BulkActionDropdownItem(BulkDownloadOption.BOOKMARKED.name, R.string.bookmarked_chapters),
                                        ),
                                ),
                            )
                        }
                        if (LibrarySelectionAction.MARK_READ in state.selectionActions) {
                            add(
                                BulkActionItem(
                                    id = LibrarySelectionAction.MARK_READ.name,
                                    iconRes = R.drawable.ic_read_24dp,
                                    labelRes = R.string.mark_as_read,
                                ),
                            )
                        }
                        if (LibrarySelectionAction.MARK_UNREAD in state.selectionActions) {
                            add(
                                BulkActionItem(
                                    id = LibrarySelectionAction.MARK_UNREAD.name,
                                    iconRes = R.drawable.ic_eye_off_24dp,
                                    labelRes = R.string.mark_as_unread,
                                ),
                            )
                        }
                        if (LibrarySelectionAction.MOVE_TO_CATEGORY in state.selectionActions && state.categories.size > 1) {
                            add(
                                BulkActionItem(
                                    id = LibrarySelectionAction.MOVE_TO_CATEGORY.name,
                                    iconRes = R.drawable.ic_label_24dp,
                                    labelRes = R.string.move_to_categories,
                                ),
                            )
                        }
                        if (LibrarySelectionAction.REMOVE in state.selectionActions) {
                            add(
                                BulkActionItem(
                                    id = LibrarySelectionAction.REMOVE.name,
                                    iconRes = R.drawable.ic_delete_24dp,
                                    labelRes = R.string.remove,
                                    isDestructive = true,
                                ),
                            )
                        }
                    }
                }
            val bulkOverlayOwner = remember { Any() }
            val selectionActiveState = rememberUpdatedState(state.selectionMode.isActive)
            val selectionActionsState = rememberUpdatedState(selectionActions)
            val onSelectionActionState = rememberUpdatedState(onSelectionAction)
            val onDownloadOptionSelectedState = rememberUpdatedState(onDownloadOptionSelected)
            val startPaddingState = rememberUpdatedState(startPadding)
            val endPaddingState = rememberUpdatedState(endPadding)
            val bottomPaddingState = rememberUpdatedState(bottomPadding)
            var bulkOverlayRegistered by remember { mutableStateOf(false) }

            val bulkOverlayContent: @Composable (HazeState?) -> Unit =
                remember(bulkOverlayOwner) {
                    { shellBlurState ->
                        var entered by remember { mutableStateOf(false) }
                        LaunchedEffect(Unit) { entered = true }
                        Box(modifier = Modifier.fillMaxSize()) {
                            BulkActionBar(
                                visible = entered && selectionActiveState.value,
                                actions = selectionActionsState.value,
                                blurState = shellBlurState,
                                onActionClick = { actionId ->
                                    LibrarySelectionAction.entries
                                        .firstOrNull { it.name == actionId }
                                        ?.let(onSelectionActionState.value)
                                },
                                onDropdownItemClick = { actionId, itemId ->
                                    if (actionId == LibrarySelectionAction.DOWNLOAD_UNREAD.name) {
                                        BulkDownloadOption.entries
                                            .firstOrNull { it.name == itemId }
                                            ?.let(onDownloadOptionSelectedState.value)
                                    }
                                },
                                modifier =
                                    Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(
                                            start = startPaddingState.value,
                                            end = endPaddingState.value,
                                            bottom = bottomPaddingState.value,
                                        ),
                            )
                        }
                    }
                }

            LaunchedEffect(mainShellState, state.selectionMode.isActive) {
                val shell = mainShellState ?: return@LaunchedEffect
                if (state.selectionMode.isActive) {
                    bulkOverlayRegistered = true
                    shell.setBulkActionBarOverlay(bulkOverlayOwner, bulkOverlayContent)
                    shell.requestBlurRefresh()
                } else if (bulkOverlayRegistered) {
                    delay(350L)
                    shell.clearBulkActionBarOverlay(bulkOverlayOwner)
                    bulkOverlayRegistered = false
                }
            }

            DisposableEffect(mainShellState) {
                onDispose {
                    mainShellState?.clearBulkActionBarOverlay(bulkOverlayOwner)
                    bulkOverlayRegistered = false
                }
            }

            if (mainShellState == null) {
                BulkActionBar(
                    visible = state.selectionMode.isActive,
                    actions = selectionActions,
                    blurState = libraryBlurState,
                    onActionClick = { actionId ->
                        LibrarySelectionAction.entries.firstOrNull { it.name == actionId }?.let(onSelectionAction)
                    },
                    onDropdownItemClick = { actionId, itemId ->
                        if (actionId == LibrarySelectionAction.DOWNLOAD_UNREAD.name) {
                            BulkDownloadOption.entries.firstOrNull { it.name == itemId }?.let(onDownloadOptionSelected)
                        }
                    },
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(start = startPadding, end = endPadding, bottom = bottomPadding),
                )
            }
        }
    }
}

private data class ContinuousCategorySection(
    val categoryIndex: Int,
    val category: CategoryUi,
    val items: List<MangaItemUi>,
    val itemKeys: List<Any>,
    val headerItemIndex: Int,
)

private fun <T> buildUniqueKeys(
    items: List<T>,
    prefix: String = "",
    keySelector: (T) -> Any,
): List<Any> {
    if (items.isEmpty()) return emptyList()
    val counts = HashMap<Any, Int>(items.size)
    return items.map { item ->
        val base = keySelector(item)
        val count = (counts[base] ?: 0) + 1
        counts[base] = count
        if (prefix.isEmpty()) {
            if (count == 1) base else "$base#$count"
        } else {
            if (count == 1) "$prefix$base" else "$prefix$base#$count"
        }
    }
}

private fun buildContinuousSections(
    state: LibraryUiState,
    groupType: Int,
    showHeaders: Boolean,
): List<ContinuousCategorySection> {
    var cursor = if (!state.globalSearchQuery.isNullOrBlank()) 1 else 0
    return state.categories.mapIndexed { index, category ->
        val rawItems = state.itemsFor(index)
        val visibleItems = if (category.isHidden) emptyList() else rawItems
        val catKey = "${groupType}_${index}_${category.id ?: "none"}"
        val itemKeys = buildUniqueKeys(visibleItems, prefix = "cat_${catKey}_manga_") { it.id }
        val headerIndex = cursor
        if (showHeaders) {
            cursor += 1
        }
        cursor += visibleItems.size
        ContinuousCategorySection(
            categoryIndex = index,
            category = category,
            items = visibleItems,
            itemKeys = itemKeys,
            headerItemIndex = headerIndex,
        )
    }
}

private fun computePreSnapIndex(
    current: Int,
    target: Int,
    totalItems: Int,
    threshold: Int,
    preSnapDistance: Int,
): Int? {
    if (totalItems <= 0) return null
    val clampedTarget = target.coerceIn(0, totalItems - 1)
    val distance = abs(clampedTarget - current)
    if (distance <= threshold) return null
    val preSnap =
        if (clampedTarget > current) {
            (clampedTarget - preSnapDistance).coerceAtLeast(current)
        } else {
            (clampedTarget + preSnapDistance).coerceAtMost(current)
        }
    return preSnap.coerceIn(0, totalItems - 1)
}

private suspend fun LazyListState.fastAnimateScrollToItem(
    target: Int,
    threshold: Int = 8,
    preSnapDistance: Int = 3,
) {
    val total = layoutInfo.totalItemsCount
    if (total <= 0) return
    val clampedTarget = target.coerceIn(0, total - 1)
    computePreSnapIndex(firstVisibleItemIndex, clampedTarget, total, threshold, preSnapDistance)?.let { preSnap ->
        scrollToItem(preSnap)
    }
    animateScrollToItem(clampedTarget)
}

private suspend fun LazyGridState.fastAnimateScrollToItem(
    target: Int,
    columns: Int,
) {
    val total = layoutInfo.totalItemsCount
    if (total <= 0) return
    val clampedTarget = target.coerceIn(0, total - 1)
    val safeColumns = columns.coerceAtLeast(1)
    computePreSnapIndex(firstVisibleItemIndex, clampedTarget, total, safeColumns * 4, safeColumns * 2)?.let { preSnap ->
        scrollToItem(preSnap)
    }
    animateScrollToItem(clampedTarget)
}

private suspend fun LazyStaggeredGridState.fastAnimateScrollToItem(
    target: Int,
    columns: Int,
) {
    val total = layoutInfo.totalItemsCount
    if (total <= 0) return
    val clampedTarget = target.coerceIn(0, total - 1)
    val safeColumns = columns.coerceAtLeast(1)
    computePreSnapIndex(firstVisibleItemIndex, clampedTarget, total, safeColumns * 4, safeColumns * 2)?.let { preSnap ->
        scrollToItem(preSnap)
    }
    animateScrollToItem(clampedTarget)
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CategorySectionHeader(
    category: CategoryUi,
    isFirst: Boolean,
    previousCollapsed: Boolean,
    isSingleCategory: Boolean,
    selectionActive: Boolean,
    showRefresh: Boolean,
    onToggleCollapse: () -> Unit,
    onSelectAll: () -> Unit,
    onSortClick: () -> Unit,
    onShuffleClick: () -> Unit,
    onRefreshClick: () -> Unit,
    onManageClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val canCollapse = !isSingleCategory && (category.id ?: -1) >= 0
    val chevronRotation by animateFloatAsState(
        targetValue = if (category.isHidden) -90f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "categoryChevronRotation",
    )
    val topSpacing =
        when {
            isFirst -> 4.dp
            previousCollapsed -> 6.dp
            else -> 16.dp
        }
    val titleText = if (isSingleCategory && category.isAlone && !category.isDynamic) "" else category.name
    val showTitleRow = titleText.isNotEmpty() || canCollapse || (selectionActive && !category.isHidden)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(top = topSpacing, bottom = 4.dp),
    ) {
        if (showTitleRow) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier =
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .combinedClickable(
                            enabled =
                                canCollapse || (selectionActive && !category.isHidden) || (!category.isDynamic && (category.id ?: -1) >= 0),
                            onClick = {
                                when {
                                    selectionActive && !category.isHidden -> onSelectAll()
                                    canCollapse -> onToggleCollapse()
                                }
                            },
                            onLongClick = {
                                if (!category.isDynamic && (category.id ?: -1) >= 0) {
                                    onManageClick()
                                }
                            },
                        ).padding(horizontal = 4.dp, vertical = 6.dp),
            ) {
                when {
                    selectionActive && !category.isHidden -> {
                        Icon(
                            imageVector =
                                if (category.isSelected) {
                                    Icons.Filled.CheckCircle
                                } else {
                                    Icons.Outlined.RadioButtonUnchecked
                                },
                            contentDescription = null,
                            tint =
                                if (category.isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    canCollapse -> {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier =
                                Modifier
                                    .size(22.dp)
                                    .graphicsLayer { rotationZ = chevronRotation },
                        )
                    }
                }
                if (titleText.isNotEmpty()) {
                    Text(
                        text = titleText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                if (titleText.isNotEmpty() && category.total > 0) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                    ) {
                        Text(
                            text = category.total.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            val sortLabel = category.sortLabel
            if (!sortLabel.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(role = Role.Button, onClick = onSortClick),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = sortLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val sortIcon =
                            when {
                                category.isRandomSort -> Icons.Rounded.Shuffle
                                category.sortArrowDown == true -> Icons.Rounded.ArrowDownward
                                category.sortArrowDown == false -> Icons.Rounded.ArrowUpward
                                else -> Icons.AutoMirrored.Rounded.Sort
                            }
                        Icon(
                            imageVector = sortIcon,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
                if (category.isRandomSort) {
                    IconButton(
                        onClick = onShuffleClick,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shuffle,
                            contentDescription = stringResource(R.string.shuffle),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            if (showRefresh && !category.isDynamic && (category.id ?: -1) >= 0 && !selectionActive && !isSingleCategory) {
                IconButton(
                    onClick = onRefreshClick,
                    enabled = !category.isRefreshing,
                    modifier = Modifier.size(36.dp),
                ) {
                    if (category.isRefreshing) {
                        LoadingIndicator(
                            modifier = Modifier.size(24.dp),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.update),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RegisterScrollOffsetProvider(
    registry: MutableMap<Int, () -> Int>,
    key: Int,
    stateKey: Any,
    provider: () -> Int,
) {
    DisposableEffect(registry, key, stateKey) {
        registry[key] = provider
        onDispose {
            if (registry[key] === provider) {
                registry.remove(key)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryContinuousContent(
    state: LibraryUiState,
    groupType: Int,
    contentPadding: PaddingValues,
    scrollOffsetProviders: MutableMap<Int, () -> Int>,
    scrollToCategoryIndex: Int,
    scrollToCategoryToken: Int,
    onVisibleCategoryChanged: (Int) -> Unit,
    onCategoryToggleCollapse: (categoryId: Int) -> Unit,
    onCategorySortClick: (categoryId: Int) -> Unit,
    onCategoryShuffleClick: (categoryId: Int) -> Unit,
    onCategoryRefreshClick: (categoryId: Int) -> Unit,
    onCategorySelectAllClick: (categoryId: Int) -> Unit,
    onCategoryManageClick: (categoryId: Int) -> Unit,
    onItemClick: (MangaItemUi) -> Unit,
    onItemLongClick: (MangaItemUi) -> Unit,
    onStartReadingClick: ((MangaItemUi) -> Unit)?,
    onGlobalSearchClick: () -> Unit,
    onPageScrollStateChanged: (categoryIndex: Int, isAtTop: Boolean, isScrolling: Boolean) -> Unit,
    onFastScrollDraggingChanged: (Boolean) -> Unit,
    blurState: HazeState? = null,
) {
    val showCategoryHeaders = state.showCategoryHeaders || state.categories.size > 1
    val isSingleCategory = state.categories.size <= 1
    val sections =
        remember(state.categories, state.itemsByCategory, state.globalSearchQuery, groupType, showCategoryHeaders) {
            buildContinuousSections(state, groupType, showCategoryHeaders)
        }
    val categoryHeaderIndices = remember(sections) { sections.map { it.headerItemIndex } }
    val currentHeaderIndices by rememberUpdatedState(categoryHeaderIndices)
    val currentOnVisibleCategoryChanged by rememberUpdatedState(onVisibleCategoryChanged)
    val currentOnPageScrollStateChanged by rememberUpdatedState(onPageScrollStateChanged)

    val globalSearchQuery = state.globalSearchQuery
    val selectedIds = state.selectionMode.selectedIds
    val selectionActive = state.selectionMode.isActive
    val layoutDirection = LocalLayoutDirection.current
    val baseStart = contentPadding.calculateStartPadding(layoutDirection)
    val baseEnd = contentPadding.calculateEndPadding(layoutDirection)
    val baseTop = contentPadding.calculateTopPadding()
    val baseBottom = contentPadding.calculateBottomPadding()
    val labelForContinuousIndex: (Int) -> String = { itemIndex ->
        if (!isSingleCategory) {
            val secIdx = categoryHeaderIndices.indexOfLast { it <= itemIndex }.coerceAtLeast(0)
            sections
                .getOrNull(secIdx)
                ?.category
                ?.name
                .orEmpty()
        } else {
            val sec = sections.firstOrNull()
            val offset = itemIndex - (sec?.headerItemIndex ?: 0) - if (showCategoryHeaders) 1 else 0
            val title =
                sec
                    ?.items
                    ?.getOrNull(offset.coerceAtLeast(0))
                    ?.title
                    .orEmpty()
            initialBubbleLabel(title)
        }
    }

    if (state.displayMode == LibraryDisplayMode.LIST) {
        val listState = rememberLazyListState()
        RegisterScrollOffsetProvider(scrollOffsetProviders, CONTINUOUS_SCROLL_KEY, listState) {
            listState.scrollOffsetFromTopPx()
        }
        val programmaticScrollCount = remember { AtomicInteger(0) }
        LaunchedEffect(listState) {
            launch {
                snapshotFlow {
                    val headers = currentHeaderIndices
                    val firstVisible = listState.firstVisibleItemIndex
                    val idx = headers.indexOfLast { it <= firstVisible }
                    if (idx >= 0) idx else 0
                }.distinctUntilChanged().collect { idx ->
                    if (programmaticScrollCount.get() == 0) {
                        currentOnVisibleCategoryChanged(idx)
                    }
                }
            }
            launch {
                snapshotFlow {
                    val firstVisible = listState.firstVisibleItemIndex
                    val idx = currentHeaderIndices.indexOfLast { it <= firstVisible }.coerceAtLeast(0)
                    val atTop = firstVisible == 0 && listState.firstVisibleItemScrollOffset == 0
                    Triple(idx, atTop, listState.isScrollInProgress)
                }.distinctUntilChanged().collect { (catIdx, atTop, scrolling) ->
                    currentOnPageScrollStateChanged(catIdx, atTop, scrolling)
                }
            }
        }
        LaunchedEffect(scrollToCategoryToken) {
            if (scrollToCategoryToken == 0) return@LaunchedEffect
            val target = currentHeaderIndices.getOrNull(scrollToCategoryIndex) ?: return@LaunchedEffect
            programmaticScrollCount.incrementAndGet()
            try {
                listState.fastAnimateScrollToItem(target)
            } finally {
                programmaticScrollCount.decrementAndGet()
            }
        }
        LaunchedEffect(state.scrollToTopToken) {
            if (state.scrollToTopToken > 0) {
                programmaticScrollCount.incrementAndGet()
                try {
                    listState.fastAnimateScrollToItem(0)
                } finally {
                    programmaticScrollCount.decrementAndGet()
                }
            }
        }
        Box(modifier = Modifier.fillMaxSize()) {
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
                    item(key = "global-search", contentType = CONTENT_TYPE_GLOBAL_SEARCH) {
                        GlobalSearchRow(query = globalSearchQuery, onClick = onGlobalSearchClick)
                    }
                }
                sections.forEachIndexed { sectionPos, section ->
                    val category = section.category
                    val catKey = "${groupType}_${section.categoryIndex}_${category.id ?: "none"}"
                    if (showCategoryHeaders) {
                        val previousCollapsed = sectionPos > 0 && sections[sectionPos - 1].category.isHidden
                        item(
                            key = "header_$catKey",
                            contentType = CONTENT_TYPE_CATEGORY_HEADER,
                        ) {
                            CategorySectionHeader(
                                category = category,
                                isFirst = sectionPos == 0,
                                previousCollapsed = previousCollapsed,
                                isSingleCategory = isSingleCategory,
                                selectionActive = selectionActive,
                                showRefresh = state.showCategoryRefresh,
                                onToggleCollapse = { category.id?.let(onCategoryToggleCollapse) },
                                onSelectAll = { category.id?.let(onCategorySelectAllClick) },
                                onSortClick = { category.id?.let(onCategorySortClick) },
                                onShuffleClick = { category.id?.let(onCategoryShuffleClick) },
                                onRefreshClick = { category.id?.let(onCategoryRefreshClick) },
                                onManageClick = { category.id?.let(onCategoryManageClick) },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                    itemsIndexed(
                        items = section.items,
                        key = { index, item -> section.itemKeys.getOrElse(index) { "cat_${catKey}_manga_${item.id}#$index" } },
                        contentType = { _, _ -> CONTENT_TYPE_LIST_ITEM },
                    ) { index, item ->
                        val shape =
                            RoundedCornerShape(
                                topStart = if (index == 0) 16.dp else 0.dp,
                                topEnd = if (index == 0) 16.dp else 0.dp,
                                bottomStart = if (index == section.items.lastIndex) 16.dp else 0.dp,
                                bottomEnd = if (index == section.items.lastIndex) 16.dp else 0.dp,
                            )
                        LibraryMangaListItem(
                            item = item,
                            badgeConfig = state.badgeConfig,
                            outlineOnCovers = state.outlineOnCovers,
                            hideStartReadingButton = state.hideStartReadingButton,
                            selected = selectionActive && item.id in selectedIds,
                            modifier = Modifier.onSecondaryClick(item.id) { onItemLongClick(item) },
                            shape = shape,
                            onClick = onItemClick,
                            onLongClick = onItemLongClick,
                            onStartReadingClick = onStartReadingClick,
                        )
                    }
                }
            }
            FastListScrollbar(
                listState = listState,
                topPadding = baseTop,
                bottomPadding = baseBottom,
                labelForIndex = labelForContinuousIndex,
                onDraggingChanged = onFastScrollDraggingChanged,
                blurState = blurState,
            )
        }
    } else {
        val density = LocalDensity.current
        val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val widthPx = with(density) { (maxWidth - baseStart - baseEnd).roundToPx() }.coerceAtLeast(1)
            val rawSliderValue = ((state.gridSize + 0.5f) * 2f).roundToInt().toFloat()
            val columns =
                LibraryGridColumns.resolve(
                    isLandscape = isLandscape,
                    portraitColumns = state.portraitColumns,
                    landscapeColumns = state.landscapeColumns,
                    autoColumns = widthPx.numberOfRowsForValue(rawSliderValue),
                )
            val currentColumns by rememberUpdatedState(columns)
            val gridContentPadding =
                PaddingValues(
                    start = baseStart + 6.dp,
                    top = baseTop + 8.dp,
                    end = baseEnd + 6.dp,
                    bottom = baseBottom + 10.dp,
                )

            if (state.useStaggeredGrid) {
                val staggeredState = rememberLazyStaggeredGridState()
                RegisterScrollOffsetProvider(scrollOffsetProviders, CONTINUOUS_SCROLL_KEY, staggeredState) {
                    staggeredState.scrollOffsetFromTopPx()
                }
                val programmaticScrollCount = remember { AtomicInteger(0) }
                LaunchedEffect(staggeredState) {
                    launch {
                        snapshotFlow {
                            val headers = currentHeaderIndices
                            val firstVisible = staggeredState.firstVisibleItemIndex
                            val idx = headers.indexOfLast { it <= firstVisible }
                            if (idx >= 0) idx else 0
                        }.distinctUntilChanged().collect { idx ->
                            if (programmaticScrollCount.get() == 0) {
                                currentOnVisibleCategoryChanged(idx)
                            }
                        }
                    }
                    launch {
                        snapshotFlow {
                            val firstVisible = staggeredState.firstVisibleItemIndex
                            val idx = currentHeaderIndices.indexOfLast { it <= firstVisible }.coerceAtLeast(0)
                            val atTop = firstVisible == 0 && staggeredState.firstVisibleItemScrollOffset == 0
                            Triple(idx, atTop, staggeredState.isScrollInProgress)
                        }.distinctUntilChanged().collect { (catIdx, atTop, scrolling) ->
                            currentOnPageScrollStateChanged(catIdx, atTop, scrolling)
                        }
                    }
                }
                LaunchedEffect(scrollToCategoryToken) {
                    if (scrollToCategoryToken == 0) return@LaunchedEffect
                    val target = currentHeaderIndices.getOrNull(scrollToCategoryIndex) ?: return@LaunchedEffect
                    programmaticScrollCount.incrementAndGet()
                    try {
                        staggeredState.fastAnimateScrollToItem(target, currentColumns)
                    } finally {
                        programmaticScrollCount.decrementAndGet()
                    }
                }
                LaunchedEffect(state.scrollToTopToken) {
                    if (state.scrollToTopToken > 0) {
                        programmaticScrollCount.incrementAndGet()
                        try {
                            staggeredState.fastAnimateScrollToItem(0, currentColumns)
                        } finally {
                            programmaticScrollCount.decrementAndGet()
                        }
                    }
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
                            contentType = CONTENT_TYPE_GLOBAL_SEARCH,
                        ) {
                            GlobalSearchRow(query = globalSearchQuery, onClick = onGlobalSearchClick)
                        }
                    }
                    sections.forEachIndexed { sectionPos, section ->
                        val category = section.category
                        val catKey = "${groupType}_${section.categoryIndex}_${category.id ?: "none"}"
                        if (showCategoryHeaders) {
                            val previousCollapsed = sectionPos > 0 && sections[sectionPos - 1].category.isHidden
                            item(
                                key = "header_$catKey",
                                span = StaggeredGridItemSpan.FullLine,
                                contentType = CONTENT_TYPE_CATEGORY_HEADER,
                            ) {
                                CategorySectionHeader(
                                    category = category,
                                    isFirst = sectionPos == 0,
                                    previousCollapsed = previousCollapsed,
                                    isSingleCategory = isSingleCategory,
                                    selectionActive = selectionActive,
                                    showRefresh = state.showCategoryRefresh,
                                    onToggleCollapse = { category.id?.let(onCategoryToggleCollapse) },
                                    onSelectAll = { category.id?.let(onCategorySelectAllClick) },
                                    onSortClick = { category.id?.let(onCategorySortClick) },
                                    onShuffleClick = { category.id?.let(onCategoryShuffleClick) },
                                    onRefreshClick = { category.id?.let(onCategoryRefreshClick) },
                                    onManageClick = { category.id?.let(onCategoryManageClick) },
                                    modifier = Modifier.animateItem(),
                                )
                            }
                        }
                        val itemContentType = staggeredContentType(state.displayMode)
                        itemsIndexed(
                            items = section.items,
                            key = { index, item -> section.itemKeys.getOrElse(index) { "cat_${catKey}_manga_${item.id}#$index" } },
                            contentType = { _, _ -> itemContentType },
                        ) { _, item ->
                            LibraryMangaGridItem(
                                item = item,
                                displayMode = state.displayMode,
                                badgeConfig = state.badgeConfig,
                                outlineOnCovers = state.outlineOnCovers,
                                hideStartReadingButton = state.hideStartReadingButton,
                                selected = selectionActive && item.id in selectedIds,
                                modifier = Modifier.onSecondaryClick(item.id) { onItemLongClick(item) },
                                staggered = true,
                                onClick = onItemClick,
                                onLongClick = onItemLongClick,
                                onStartReadingClick = onStartReadingClick,
                            )
                        }
                    }
                }
                FastStaggeredGridScrollbar(
                    staggeredState = staggeredState,
                    topPadding = baseTop,
                    bottomPadding = baseBottom,
                    labelForIndex = labelForContinuousIndex,
                    onDraggingChanged = onFastScrollDraggingChanged,
                    blurState = blurState,
                )
            } else {
                val gridState = rememberLazyGridState()
                RegisterScrollOffsetProvider(scrollOffsetProviders, CONTINUOUS_SCROLL_KEY, gridState) {
                    gridState.scrollOffsetFromTopPx()
                }
                val programmaticScrollCount = remember { AtomicInteger(0) }
                LaunchedEffect(gridState) {
                    launch {
                        snapshotFlow {
                            val headers = currentHeaderIndices
                            val firstVisible = gridState.firstVisibleItemIndex
                            val idx = headers.indexOfLast { it <= firstVisible }
                            if (idx >= 0) idx else 0
                        }.distinctUntilChanged().collect { idx ->
                            if (programmaticScrollCount.get() == 0) {
                                currentOnVisibleCategoryChanged(idx)
                            }
                        }
                    }
                    launch {
                        snapshotFlow {
                            val firstVisible = gridState.firstVisibleItemIndex
                            val idx = currentHeaderIndices.indexOfLast { it <= firstVisible }.coerceAtLeast(0)
                            val atTop = firstVisible == 0 && gridState.firstVisibleItemScrollOffset == 0
                            Triple(idx, atTop, gridState.isScrollInProgress)
                        }.distinctUntilChanged().collect { (catIdx, atTop, scrolling) ->
                            currentOnPageScrollStateChanged(catIdx, atTop, scrolling)
                        }
                    }
                }
                LaunchedEffect(scrollToCategoryToken) {
                    if (scrollToCategoryToken == 0) return@LaunchedEffect
                    val target = currentHeaderIndices.getOrNull(scrollToCategoryIndex) ?: return@LaunchedEffect
                    programmaticScrollCount.incrementAndGet()
                    try {
                        gridState.fastAnimateScrollToItem(target, currentColumns)
                    } finally {
                        programmaticScrollCount.decrementAndGet()
                    }
                }
                LaunchedEffect(state.scrollToTopToken) {
                    if (state.scrollToTopToken > 0) {
                        programmaticScrollCount.incrementAndGet()
                        try {
                            gridState.fastAnimateScrollToItem(0, currentColumns)
                        } finally {
                            programmaticScrollCount.decrementAndGet()
                        }
                    }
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
                            contentType = CONTENT_TYPE_GLOBAL_SEARCH,
                        ) {
                            GlobalSearchRow(query = globalSearchQuery, onClick = onGlobalSearchClick)
                        }
                    }
                    sections.forEachIndexed { sectionPos, section ->
                        val category = section.category
                        val catKey = "${groupType}_${section.categoryIndex}_${category.id ?: "none"}"
                        if (showCategoryHeaders) {
                            val previousCollapsed = sectionPos > 0 && sections[sectionPos - 1].category.isHidden
                            item(
                                key = "header_$catKey",
                                span = { GridItemSpan(maxLineSpan) },
                                contentType = CONTENT_TYPE_CATEGORY_HEADER,
                            ) {
                                CategorySectionHeader(
                                    category = category,
                                    isFirst = sectionPos == 0,
                                    previousCollapsed = previousCollapsed,
                                    isSingleCategory = isSingleCategory,
                                    selectionActive = selectionActive,
                                    showRefresh = state.showCategoryRefresh,
                                    onToggleCollapse = { category.id?.let(onCategoryToggleCollapse) },
                                    onSelectAll = { category.id?.let(onCategorySelectAllClick) },
                                    onSortClick = { category.id?.let(onCategorySortClick) },
                                    onShuffleClick = { category.id?.let(onCategoryShuffleClick) },
                                    onRefreshClick = { category.id?.let(onCategoryRefreshClick) },
                                    onManageClick = { category.id?.let(onCategoryManageClick) },
                                    modifier = Modifier.animateItem(),
                                )
                            }
                        }
                        val itemContentType = gridContentType(state.displayMode)
                        itemsIndexed(
                            items = section.items,
                            key = { index, item -> section.itemKeys.getOrElse(index) { "cat_${catKey}_manga_${item.id}#$index" } },
                            contentType = { _, _ -> itemContentType },
                        ) { _, item ->
                            LibraryMangaGridItem(
                                item = item,
                                displayMode = state.displayMode,
                                badgeConfig = state.badgeConfig,
                                outlineOnCovers = state.outlineOnCovers,
                                hideStartReadingButton = state.hideStartReadingButton,
                                selected = selectionActive && item.id in selectedIds,
                                modifier = Modifier.onSecondaryClick(item.id) { onItemLongClick(item) },
                                onClick = onItemClick,
                                onLongClick = onItemLongClick,
                                onStartReadingClick = onStartReadingClick,
                            )
                        }
                    }
                }
                FastGridScrollbar(
                    gridState = gridState,
                    topPadding = baseTop,
                    bottomPadding = baseBottom,
                    labelForIndex = labelForContinuousIndex,
                    onDraggingChanged = onFastScrollDraggingChanged,
                    blurState = blurState,
                )
            }
        }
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
    groupType: Int,
    categoryIndex: Int,
    contentPadding: PaddingValues,
    scrollOffsetProviders: MutableMap<Int, () -> Int>,
    onItemClick: (MangaItemUi) -> Unit,
    onItemLongClick: (MangaItemUi) -> Unit,
    onStartReadingClick: ((MangaItemUi) -> Unit)?,
    onGlobalSearchClick: () -> Unit,
    onPageScrollStateChanged: (categoryIndex: Int, isAtTop: Boolean, isScrolling: Boolean) -> Unit,
    onFastScrollDraggingChanged: (Boolean) -> Unit,
    blurState: HazeState? = null,
) {
    val items = state.itemsFor(categoryIndex)
    val globalSearchQuery = state.globalSearchQuery
    val layoutDirection = LocalLayoutDirection.current
    val baseStart = contentPadding.calculateStartPadding(layoutDirection)
    val baseEnd = contentPadding.calculateEndPadding(layoutDirection)
    val baseTop = contentPadding.calculateTopPadding()
    val baseBottom = contentPadding.calculateBottomPadding()
    val labelForPageIndex: (Int) -> String = { itemIndex ->
        val offset = itemIndex - if (globalSearchQuery != null) 1 else 0
        initialBubbleLabel(items.getOrNull(offset.coerceAtLeast(0))?.title.orEmpty())
    }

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
    val itemKeys = remember(items, groupType, categoryIndex) { buildUniqueKeys(items, prefix = "${groupType}_${categoryIndex}_") { it.id } }

    if (state.displayMode == LibraryDisplayMode.LIST) {
        val listState = rememberLazyListState()
        RegisterScrollOffsetProvider(scrollOffsetProviders, categoryIndex, listState) {
            listState.scrollOffsetFromTopPx()
        }
        LaunchedEffect(listState) {
            snapshotFlow {
                (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0) to
                    listState.isScrollInProgress
            }.distinctUntilChanged().collect { (atTop, scrolling) ->
                onPageScrollStateChanged(categoryIndex, atTop, scrolling)
            }
        }
        LaunchedEffect(state.scrollToTopToken) {
            if (state.scrollToTopToken > 0) listState.fastAnimateScrollToItem(0)
        }
        Box(modifier = Modifier.fillMaxSize()) {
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
                    item(key = "global-search", contentType = CONTENT_TYPE_GLOBAL_SEARCH) {
                        GlobalSearchRow(query = globalSearchQuery, onClick = onGlobalSearchClick)
                    }
                }
                itemsIndexed(
                    items = items,
                    key = { index, item -> itemKeys.getOrElse(index) { "${groupType}_${categoryIndex}_${item.id}#$index" } },
                    contentType = { _, _ -> CONTENT_TYPE_LIST_ITEM },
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
                        modifier = Modifier.onSecondaryClick(item.id) { onItemLongClick(item) },
                        shape = shape,
                        onClick = onItemClick,
                        onLongClick = onItemLongClick,
                        onStartReadingClick = onStartReadingClick,
                    )
                }
            }
            FastListScrollbar(
                listState = listState,
                topPadding = baseTop,
                bottomPadding = baseBottom,
                labelForIndex = labelForPageIndex,
                onDraggingChanged = onFastScrollDraggingChanged,
                blurState = blurState,
            )
        }
    } else {
        val density = LocalDensity.current
        val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val widthPx = with(density) { (maxWidth - baseStart - baseEnd).roundToPx() }.coerceAtLeast(1)
            val rawSliderValue = ((state.gridSize + 0.5f) * 2f).roundToInt().toFloat()
            val columns =
                LibraryGridColumns.resolve(
                    isLandscape = isLandscape,
                    portraitColumns = state.portraitColumns,
                    landscapeColumns = state.landscapeColumns,
                    autoColumns = widthPx.numberOfRowsForValue(rawSliderValue),
                )
            val currentColumns by rememberUpdatedState(columns)
            val gridContentPadding =
                PaddingValues(
                    start = baseStart + 6.dp,
                    top = baseTop + 8.dp,
                    end = baseEnd + 6.dp,
                    bottom = baseBottom + 10.dp,
                )

            if (state.useStaggeredGrid) {
                val staggeredState = rememberLazyStaggeredGridState()
                RegisterScrollOffsetProvider(scrollOffsetProviders, categoryIndex, staggeredState) {
                    staggeredState.scrollOffsetFromTopPx()
                }
                LaunchedEffect(staggeredState) {
                    snapshotFlow {
                        (staggeredState.firstVisibleItemIndex == 0 && staggeredState.firstVisibleItemScrollOffset == 0) to
                            staggeredState.isScrollInProgress
                    }.distinctUntilChanged().collect { (atTop, scrolling) ->
                        onPageScrollStateChanged(categoryIndex, atTop, scrolling)
                    }
                }
                LaunchedEffect(state.scrollToTopToken) {
                    if (state.scrollToTopToken > 0) staggeredState.fastAnimateScrollToItem(0, currentColumns)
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
                            contentType = CONTENT_TYPE_GLOBAL_SEARCH,
                        ) {
                            GlobalSearchRow(query = globalSearchQuery, onClick = onGlobalSearchClick)
                        }
                    }
                    val itemContentType = staggeredContentType(state.displayMode)
                    itemsIndexed(
                        items = items,
                        key = { index, item -> itemKeys.getOrElse(index) { "${groupType}_${categoryIndex}_${item.id}#$index" } },
                        contentType = { _, _ -> itemContentType },
                    ) { _, item ->
                        LibraryMangaGridItem(
                            item = item,
                            displayMode = state.displayMode,
                            badgeConfig = state.badgeConfig,
                            outlineOnCovers = state.outlineOnCovers,
                            hideStartReadingButton = state.hideStartReadingButton,
                            selected = selectionActive && item.id in selectedIds,
                            modifier = Modifier.onSecondaryClick(item.id) { onItemLongClick(item) },
                            staggered = true,
                            onClick = onItemClick,
                            onLongClick = onItemLongClick,
                            onStartReadingClick = onStartReadingClick,
                        )
                    }
                }
                FastStaggeredGridScrollbar(
                    staggeredState = staggeredState,
                    topPadding = baseTop,
                    bottomPadding = baseBottom,
                    labelForIndex = labelForPageIndex,
                    onDraggingChanged = onFastScrollDraggingChanged,
                    blurState = blurState,
                )
            } else {
                val gridState = rememberLazyGridState()
                RegisterScrollOffsetProvider(scrollOffsetProviders, categoryIndex, gridState) {
                    gridState.scrollOffsetFromTopPx()
                }
                LaunchedEffect(gridState) {
                    snapshotFlow {
                        (gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0) to
                            gridState.isScrollInProgress
                    }.distinctUntilChanged().collect { (atTop, scrolling) ->
                        onPageScrollStateChanged(categoryIndex, atTop, scrolling)
                    }
                }
                LaunchedEffect(state.scrollToTopToken) {
                    if (state.scrollToTopToken > 0) gridState.fastAnimateScrollToItem(0, currentColumns)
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
                            contentType = CONTENT_TYPE_GLOBAL_SEARCH,
                        ) {
                            GlobalSearchRow(query = globalSearchQuery, onClick = onGlobalSearchClick)
                        }
                    }
                    val itemContentType = gridContentType(state.displayMode)
                    itemsIndexed(
                        items = items,
                        key = { index, item -> itemKeys.getOrElse(index) { "${groupType}_${categoryIndex}_${item.id}#$index" } },
                        contentType = { _, _ -> itemContentType },
                    ) { _, item ->
                        LibraryMangaGridItem(
                            item = item,
                            displayMode = state.displayMode,
                            badgeConfig = state.badgeConfig,
                            outlineOnCovers = state.outlineOnCovers,
                            hideStartReadingButton = state.hideStartReadingButton,
                            selected = selectionActive && item.id in selectedIds,
                            modifier = Modifier.onSecondaryClick(item.id) { onItemLongClick(item) },
                            onClick = onItemClick,
                            onLongClick = onItemLongClick,
                            onStartReadingClick = onStartReadingClick,
                        )
                    }
                }
                FastGridScrollbar(
                    gridState = gridState,
                    topPadding = baseTop,
                    bottomPadding = baseBottom,
                    labelForIndex = labelForPageIndex,
                    onDraggingChanged = onFastScrollDraggingChanged,
                    blurState = blurState,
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
    blurState: HazeState? = null,
    onSelect: (Int) -> Unit = {},
    onLongPress: (Int) -> Unit = {},
    visible: Boolean = true,
) {
    if (!visible || categories.isEmpty()) return
    val safeIndex = selectedIndex.coerceIn(0, categories.lastIndex)
    val maxVisibleDots = 7
    val windowStart =
        if (categories.size <= maxVisibleDots) {
            0
        } else {
            (safeIndex - maxVisibleDots / 2).coerceIn(0, categories.size - maxVisibleDots)
        }
    val windowEnd = minOf(categories.size, windowStart + maxVisibleDots)
    val blurBarsEnabled = LocalBlurBarsEnabled.current

    Surface(
        shape = CircleShape,
        color =
            when {
                blurState != null -> Color.Transparent
                blurBarsEnabled -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.84f)
                else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
            },
        contentColor = MaterialTheme.colorScheme.onSurface,
        border =
            BorderStroke(
                if (blurState != null || blurBarsEnabled) 0.75.dp else 1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            ),
        shadowElevation = if (blurState != null || blurBarsEnabled) 4.dp else 8.dp,
        tonalElevation = if (blurState != null || blurBarsEnabled) 0.dp else 4.dp,
        modifier =
            modifier
                .clip(CircleShape)
                .blurBarBackground(
                    blurState,
                    MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
                    blurRadius = 18.dp,
                ),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier =
                Modifier
                    .padding(vertical = 4.dp, horizontal = 3.dp)
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                        onLongClick = { onLongPress(safeIndex) },
                    ),
        ) {
            IconButton(
                onClick = { onSelect((safeIndex - 1).coerceAtLeast(0)) },
                enabled = safeIndex > 0,
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = stringResource(R.string.previous_title),
                    tint =
                        if (safeIndex > 0) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
                        },
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            for (index in windowStart until windowEnd) {
                val category = categories[index]
                val selected = index == safeIndex
                val dotHeight by animateDpAsState(
                    targetValue = if (selected) 18.dp else 6.dp,
                    animationSpec =
                        spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    label = "hopperDotHeight",
                )
                val dotColor by animateColorAsState(
                    targetValue =
                        if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f)
                        },
                    label = "hopperDotColor",
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .clip(CircleShape)
                            .combinedClickable(
                                onClick = { onSelect(index) },
                                onLongClick = { onLongPress(index) },
                            ).padding(horizontal = 11.dp, vertical = 3.dp)
                            .semantics {
                                role = Role.Tab
                                contentDescription = category.name
                            },
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(width = 6.dp, height = dotHeight)
                                .clip(CircleShape)
                                .background(dotColor),
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            IconButton(
                onClick = { onSelect((safeIndex + 1).coerceAtMost(categories.lastIndex)) },
                enabled = safeIndex < categories.lastIndex,
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.next_title),
                    tint =
                        if (safeIndex < categories.lastIndex) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
                        },
                    modifier = Modifier.size(20.dp),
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
    useCategoryTabs: Boolean = false,
): LibraryUiState =
    LibraryUiState(
        categories =
            listOf(
                CategoryUi(id = 0, name = "Default", total = 8, unread = 12, sortLabel = "Title", sortArrowDown = false),
                CategoryUi(id = 1, name = "Reading", total = 4, unread = 5, sortLabel = "Last read", sortArrowDown = true),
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
        useCategoryTabs = useCategoryTabs,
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

@Preview(name = "Library tabs", widthDp = 360, heightDp = 640, showBackground = true)
@Composable
private fun LibraryScreenTabsPreview() {
    AppComposeTheme {
        LibraryScreen(state = fakeLibraryState(useCategoryTabs = true))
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

@Composable
internal fun Modifier.onSecondaryClick(
    key: Any? = Unit,
    onSecondaryClick: () -> Unit,
): Modifier {
    val currentOnSecondaryClick by rememberUpdatedState(onSecondaryClick)
    return this.pointerInput(key) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                    event.changes.forEach { it.consume() }
                    currentOnSecondaryClick()
                }
            }
        }
    }
}
