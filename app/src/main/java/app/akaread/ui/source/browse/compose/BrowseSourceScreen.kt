package app.akaread.ui.source.browse.compose

import android.content.res.Configuration
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.rememberHazeState
import app.akaread.R
import app.akaread.presentation.core.components.AkaDropdownMenu
import app.akaread.presentation.core.components.AkaDropdownMenuItem
import app.akaread.presentation.core.components.EmptyScreen
import app.akaread.presentation.core.components.MangaCover
import app.akaread.presentation.library.FastGridScrollbar
import app.akaread.presentation.library.FastListScrollbar
import app.akaread.presentation.library.initialBubbleLabel
import app.akaread.presentation.library.onSecondaryClick
import app.akaread.ui.library.LibraryGridColumns
import app.akaread.ui.library.LibraryItem
import app.akaread.ui.main.compose.LocalBlurBarsEnabled
import app.akaread.ui.main.compose.blurBarBackground
import app.akaread.ui.main.compose.blurBarSource
import app.akaread.ui.main.compose.slideBlurBarVertically
import app.akaread.util.view.numberOfRowsForValue
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.roundToInt

private const val LOAD_MORE_THRESHOLD = 4

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BrowseSourceScreen(
    state: BrowseSourceUiState,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    bottomBarHiddenProgressProvider: () -> Float = { 0f },
    nestedScrollConnection: NestedScrollConnection? = null,
    listState: LazyListState = rememberLazyListState(),
    gridState: LazyGridState = rememberLazyGridState(),
    modifier: Modifier = Modifier,
    onMangaClick: (Int, BrowseMangaUi) -> Unit = { _, _ -> },
    onMangaToggleFavorite: (Int, BrowseMangaUi) -> Unit = { _, _ -> },
    onPopularClick: () -> Unit = {},
    onLatestClick: () -> Unit = {},
    onFilterClick: () -> Unit = {},
    onRetryClick: () -> Unit = {},
    onOpenInWebViewClick: () -> Unit = {},
    onLocalSourceHelpClick: () -> Unit = {},
    onLoadMore: () -> Unit = {},
    onFirstVisibleIndexChange: (Int) -> Unit = {},
    onBarHeightChange: (Int) -> Unit = {},
) {
    val currentOnFirstVisible by rememberUpdatedState(onFirstVisibleIndexChange)
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val startPadding = contentPadding.calculateStartPadding(layoutDirection)
    val endPadding = contentPadding.calculateEndPadding(layoutDirection)
    val topPadding = contentPadding.calculateTopPadding()
    val bottomPadding = contentPadding.calculateBottomPadding()
    val blurBarsEnabled = LocalBlurBarsEnabled.current
    val hazeState = rememberHazeState()
    val blurState = if (blurBarsEnabled) hazeState else null
    var floatingBarHeightPx by remember { mutableIntStateOf(0) }
    val scrollModifier =
        if (nestedScrollConnection != null) {
            Modifier.nestedScroll(nestedScrollConnection)
        } else {
            Modifier
        }

    LaunchedEffect(state.scrollResetToken) {
        if (state.scrollResetToken > 0) {
            if (state.isListMode) {
                listState.scrollToItem(0)
            } else {
                gridState.scrollToItem(0)
            }
        }
    }
    LaunchedEffect(state.scrollRestoreToken) {
        if (state.scrollRestoreToken > 0 && state.items.isNotEmpty()) {
            val index = state.scrollRestoreIndex.coerceIn(0, state.items.lastIndex)
            if (state.isListMode) {
                listState.scrollToItem(index)
            } else {
                gridState.scrollToItem(index)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().blurBarSource(blurState)) {
        when {
            state.errorMessage != null && state.items.isEmpty() -> {
                BrowseErrorContent(
                    state = state,
                    topPadding = topPadding,
                    bottomPadding = bottomPadding + if (state.showFloatingBar) 72.dp else 16.dp,
                    onRetryClick = onRetryClick,
                    onOpenInWebViewClick = onOpenInWebViewClick,
                    onLocalSourceHelpClick = onLocalSourceHelpClick,
                )
            }
            state.items.isEmpty() && state.isLoading -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(top = topPadding, bottom = bottomPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    LoadingIndicator()
                }
            }
            state.items.isEmpty() -> {
                EmptyScreen(
                    title = stringResource(R.string.no_results_found),
                    icon = Icons.Filled.Search,
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(
                                top = topPadding,
                                bottom = bottomPadding + if (state.showFloatingBar) 72.dp else 16.dp,
                            ),
                )
            }
            state.items.isNotEmpty() -> {
                val itemKeys = remember(state.items) { buildUniqueBrowseItemKeys(state.items) }
                if (state.isListMode) {
                    ListLoadMoreEffect(
                        listState = listState,
                        totalItems = state.items.size,
                        isLoadingMore = state.isLoadingMore,
                        onFirstVisibleIndexChange = currentOnFirstVisible,
                        onLoadMore = onLoadMore,
                    )
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().then(scrollModifier),
                        contentPadding =
                            PaddingValues(
                                top = topPadding,
                                bottom = bottomPadding + if (state.showFloatingBar) 72.dp else 8.dp,
                            ),
                    ) {
                        itemsIndexed(
                            items = state.items,
                            key = { index, _ -> itemKeys.getOrElse(index) { "idx-$index" } },
                            contentType = { _, _ -> "browse-list" },
                        ) { index, item ->
                            BrowseListItem(
                                item = item,
                                outlineOnCovers = state.outlineOnCovers,
                                onClick = { onMangaClick(index, item) },
                                onToggleFavorite = { onMangaToggleFavorite(index, item) },
                            )
                        }
                        if (state.isLoadingMore) {
                            item(key = "browse-loading-more", contentType = "browse-footer") {
                                BrowseLoadingFooter()
                            }
                        }
                    }
                } else {
                    GridLoadMoreEffect(
                        gridState = gridState,
                        totalItems = state.items.size,
                        isLoadingMore = state.isLoadingMore,
                        onFirstVisibleIndexChange = currentOnFirstVisible,
                        onLoadMore = onLoadMore,
                    )
                    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val widthPx = with(density) { (maxWidth - startPadding - endPadding).roundToPx() }.coerceAtLeast(1)
                        val rawSliderValue = ((state.gridSize + 0.5f) * 2f).roundToInt().toFloat()
                        val columns =
                            LibraryGridColumns.resolve(
                                isLandscape = isLandscape,
                                portraitColumns = state.portraitColumns,
                                landscapeColumns = state.landscapeColumns,
                                autoColumns = widthPx.numberOfRowsForValue(rawSliderValue),
                            )
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(columns),
                            state = gridState,
                            modifier = Modifier.fillMaxSize().then(scrollModifier),
                            contentPadding =
                                PaddingValues(
                                    start = startPadding + 6.dp,
                                    end = endPadding + 6.dp,
                                    top = topPadding + 8.dp,
                                    bottom = bottomPadding + if (state.showFloatingBar) 72.dp else 8.dp,
                                ),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            itemsIndexed(
                                items = state.items,
                                key = { index, _ -> itemKeys.getOrElse(index) { "idx-$index" } },
                                contentType = { _, _ -> "browse-grid" },
                            ) { index, item ->
                                BrowseGridItem(
                                    item = item,
                                    libraryLayoutType = state.libraryLayoutType,
                                    outlineOnCovers = state.outlineOnCovers,
                                    onClick = { onMangaClick(index, item) },
                                    onToggleFavorite = { onMangaToggleFavorite(index, item) },
                                )
                            }
                            if (state.isLoadingMore) {
                                item(
                                    key = "browse-loading-more",
                                    span = { GridItemSpan(maxLineSpan) },
                                    contentType = "browse-footer",
                                ) {
                                    BrowseLoadingFooter()
                                }
                            }
                        }
                    }
                }
            }
        }
        }

        if (state.items.isNotEmpty()) {
            val scrollbarBottom = bottomPadding + if (state.showFloatingBar) 72.dp else 8.dp
            if (state.isListMode) {
                FastListScrollbar(
                    listState = listState,
                    topPadding = topPadding,
                    bottomPadding = scrollbarBottom,
                    labelForIndex = { idx -> state.items.getOrNull(idx)?.title?.let(::initialBubbleLabel).orEmpty() },
                    blurState = blurState,
                )
            } else {
                FastGridScrollbar(
                    gridState = gridState,
                    topPadding = topPadding,
                    bottomPadding = scrollbarBottom,
                    labelForIndex = { idx -> state.items.getOrNull(idx)?.title?.let(::initialBubbleLabel).orEmpty() },
                    blurState = blurState,
                )
            }
        }

        if (state.showFloatingBar) {
            val pillShape = RoundedCornerShape(50)
            val bottomOffsetPx = with(density) { (bottomPadding + 16.dp).toPx() }
            Box(
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(bottom = bottomPadding + 8.dp)
                        .slideBlurBarVertically {
                            (floatingBarHeightPx + bottomOffsetPx) * bottomBarHiddenProgressProvider().coerceIn(0f, 1f)
                        },
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = pillShape,
                    color =
                        if (blurState != null) {
                            Color.Transparent
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border =
                        if (blurState != null) {
                            BorderStroke(
                                0.75.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                            )
                        } else {
                            null
                        },
                    tonalElevation = if (blurState != null) 0.dp else 3.dp,
                    shadowElevation = if (blurState != null) 0.dp else 6.dp,
                    modifier =
                        Modifier
                            .onSizeChanged {
                                floatingBarHeightPx = it.height
                                onBarHeightChange(it.height)
                            }.clip(pillShape)
                            .blurBarBackground(
                                blurState = blurState,
                                tint = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                                blurRadius = 18.dp,
                            ),
                ) {
                    Row(
                        modifier = Modifier.padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BrowseBarButton(
                            text = stringResource(R.string.popular),
                            selected = state.popularChecked,
                            onClick = onPopularClick,
                            iconRes =
                                if (state.popularChecked) {
                                    R.drawable.ic_heart_24dp
                                } else {
                                    R.drawable.ic_heart_outline_24dp
                                },
                        )
                        if (state.showLatestButton) {
                            BrowseBarButton(
                                text = stringResource(R.string.latest),
                                selected = state.latestChecked,
                                onClick = onLatestClick,
                                iconRes =
                                    if (state.latestChecked) {
                                        R.drawable.ic_new_releases_24dp
                                    } else {
                                        R.drawable.ic_new_releases_outline_24dp
                                    },
                            )
                        }
                        if (state.showFilterButton) {
                            BrowseBarButton(
                                text = stringResource(R.string.filter),
                                selected = state.filterChecked,
                                onClick = onFilterClick,
                                iconRes = R.drawable.ic_filter_list_24dp,
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun buildUniqueBrowseItemKeys(items: List<BrowseMangaUi>): List<Any> {
    if (items.isEmpty()) return emptyList()
    val counts = HashMap<Long, Int>(items.size)
    return items.mapIndexed { index, item ->
        if (item.id == -1L) {
            "idx-$index"
        } else {
            val count = (counts[item.id] ?: 0) + 1
            counts[item.id] = count
            if (count == 1) item.id else "${item.id}#$count"
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BrowseLoadingFooter() {
    Box(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        LoadingIndicator(modifier = Modifier.size(36.dp))
    }
}

@Composable
private fun BrowseErrorContent(
    state: BrowseSourceUiState,
    topPadding: Dp,
    bottomPadding: Dp,
    onRetryClick: () -> Unit,
    onOpenInWebViewClick: () -> Unit,
    onLocalSourceHelpClick: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(top = topPadding + 32.dp, bottom = bottomPadding, start = 24.dp, end = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter =
                painterResource(
                    if (state.showOpenInWebViewAction) R.drawable.ic_browse_off_24dp else R.drawable.ic_local_library_24dp,
                ),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(64.dp),
        )
        Spacer(modifier = Modifier.size(16.dp))
        Text(
            text = state.errorMessage.orEmpty(),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.size(16.dp))
        if (state.showRetryAction) {
            Button(onClick = onRetryClick) {
                Text(text = stringResource(R.string.retry))
            }
        }
        if (state.showLocalSourceHelpAction) {
            TextButton(onClick = onLocalSourceHelpClick) {
                Text(text = stringResource(R.string.local_source_help_guide))
            }
        }
        if (state.showOpenInWebViewAction) {
            TextButton(onClick = onOpenInWebViewClick) {
                Text(text = stringResource(R.string.open_in_webview))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BrowseBarButton(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    iconRes: Int? = null,
) {
    val containerColor by animateColorAsState(
        targetValue =
            if (selected) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                Color.Transparent
            },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "browseBarContainer",
    )
    val contentColor by animateColorAsState(
        targetValue =
            if (selected) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "browseBarContent",
    )
    val segmentShape = RoundedCornerShape(50)
    Surface(
        shape = segmentShape,
        color = containerColor,
        contentColor = contentColor,
        modifier =
            Modifier
                .clip(segmentShape)
                .combinedClickable(role = Role.Button, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (iconRes != null) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BrowseGridItem(
    item: BrowseMangaUi,
    libraryLayoutType: Int,
    outlineOnCovers: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    var removeMenuExpanded by remember(item.id, item.url, item.isFavorite) { mutableStateOf(false) }
    val dimmed = item.isFavorite || item.isDuplicateInLibrary
    val coverShape = RoundedCornerShape(6.dp)
    val coverModifier =
        Modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3f)
            .clip(coverShape)
            .then(if (outlineOnCovers) Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, coverShape) else Modifier)
    val triggerLongClick = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (item.isFavorite) {
            removeMenuExpanded = true
        } else {
            onToggleFavorite()
        }
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .onSecondaryClick(item.id, triggerLongClick)
                    .combinedClickable(role = Role.Button, onClick = onClick, onLongClick = triggerLongClick),
        ) {
            when (libraryLayoutType) {
                LibraryItem.LAYOUT_COMPACT_GRID -> {
                    Box(modifier = coverModifier) {
                        MangaCover(
                            model = item.coverModel,
                            modifier = Modifier.fillMaxSize().then(if (dimmed) Modifier.alpha(0.34f) else Modifier),
                            contentDescription = item.title,
                        )
                        Box(
                            modifier =
                                Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)),
                                        ),
                                    ).padding(horizontal = 8.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BrowseGridBadges(item = item)
                    }
                }
                LibraryItem.LAYOUT_COVER_ONLY_GRID -> {
                    Box(modifier = coverModifier) {
                        MangaCover(
                            model = item.coverModel,
                            modifier = Modifier.fillMaxSize().then(if (dimmed) Modifier.alpha(0.34f) else Modifier),
                            contentDescription = item.title,
                        )
                        BrowseGridBadges(item = item)
                    }
                }
                else -> {
                    Box(
                        modifier = coverModifier,
                    ) {
                        MangaCover(
                            model = item.coverModel,
                            modifier = Modifier.fillMaxSize().then(if (dimmed) Modifier.alpha(0.34f) else Modifier),
                            contentDescription = item.title,
                        )
                        BrowseGridBadges(item = item)
                    }
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
        if (item.isFavorite) {
            AkaDropdownMenu(
                expanded = removeMenuExpanded,
                onDismissRequest = { removeMenuExpanded = false },
            ) {
                AkaDropdownMenuItem(
                    text = stringResource(R.string.remove_from_library),
                    destructive = true,
                    onClick = {
                        removeMenuExpanded = false
                        onToggleFavorite()
                    },
                )
            }
        }
    }
}

@Composable
private fun BrowseGridBadges(item: BrowseMangaUi) {
    if (!item.isFavorite && !item.isDuplicateInLibrary) return
    Column(
        modifier = Modifier.padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (item.isFavorite) {
            BrowseBadge(text = stringResource(R.string.in_library))
        }
        if (item.isDuplicateInLibrary) {
            BrowseBadge(text = stringResource(R.string.duplicate_in_library))
        }
    }
}

@Composable
private fun BrowseBadge(
    text: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(4.dp),
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BrowseListItem(
    item: BrowseMangaUi,
    outlineOnCovers: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    var removeMenuExpanded by remember(item.id, item.url, item.isFavorite) { mutableStateOf(false) }
    val dimmed = item.isFavorite || item.isDuplicateInLibrary
    val coverShape = RoundedCornerShape(6.dp)
    val triggerLongClick = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (item.isFavorite) {
            removeMenuExpanded = true
        } else {
            onToggleFavorite()
        }
    }

    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .onSecondaryClick(item.id, triggerLongClick)
                    .combinedClickable(role = Role.Button, onClick = onClick, onLongClick = triggerLongClick)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MangaCover(
                model = item.coverModel,
                modifier =
                    Modifier
                        .size(width = 52.dp, height = 72.dp)
                        .clip(coverShape)
                        .then(
                            if (outlineOnCovers) {
                                Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, coverShape)
                            } else {
                                Modifier
                            },
                        ).then(if (dimmed) Modifier.alpha(0.34f) else Modifier),
                contentDescription = item.title,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.isFavorite || item.isDuplicateInLibrary) {
                    Spacer(modifier = Modifier.size(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (item.isFavorite) {
                            BrowseBadge(text = stringResource(R.string.in_library))
                        }
                        if (item.isDuplicateInLibrary) {
                            BrowseBadge(text = stringResource(R.string.duplicate_in_library))
                        }
                    }
                }
            }
        }
        if (item.isFavorite) {
            AkaDropdownMenu(
                expanded = removeMenuExpanded,
                onDismissRequest = { removeMenuExpanded = false },
            ) {
                AkaDropdownMenuItem(
                    text = stringResource(R.string.remove_from_library),
                    destructive = true,
                    onClick = {
                        removeMenuExpanded = false
                        onToggleFavorite()
                    },
                )
            }
        }
    }
}

@Composable
private fun GridLoadMoreEffect(
    gridState: LazyGridState,
    totalItems: Int,
    isLoadingMore: Boolean,
    onFirstVisibleIndexChange: (Int) -> Unit,
    onLoadMore: () -> Unit,
) {
    val currentTotal by rememberUpdatedState(totalItems)
    val currentLoading by rememberUpdatedState(isLoadingMore)
    val currentOnLoadMore by rememberUpdatedState(onLoadMore)
    val currentOnFirstVisible by rememberUpdatedState(onFirstVisibleIndexChange)

    LaunchedEffect(gridState) {
        snapshotFlow {
            val info = gridState.layoutInfo.visibleItemsInfo
            val first = info.firstOrNull()?.index ?: -1
            val last = info.lastOrNull()?.index ?: -1
            val total = currentTotal
            val shouldLoad = total > 0 && !currentLoading && last >= total - LOAD_MORE_THRESHOLD
            first to shouldLoad
        }.distinctUntilChanged().collect { (first, shouldLoad) ->
            if (first >= 0) currentOnFirstVisible(first)
            if (shouldLoad) currentOnLoadMore()
        }
    }
    LaunchedEffect(totalItems, isLoadingMore) {
        val total = currentTotal
        if (total > 0 && !isLoadingMore) {
            val last =
                gridState.layoutInfo.visibleItemsInfo
                    .lastOrNull()
                    ?.index ?: -1
            if (last >= total - LOAD_MORE_THRESHOLD) {
                onLoadMore()
            }
        }
    }
}

@Composable
private fun ListLoadMoreEffect(
    listState: LazyListState,
    totalItems: Int,
    isLoadingMore: Boolean,
    onFirstVisibleIndexChange: (Int) -> Unit,
    onLoadMore: () -> Unit,
) {
    val currentTotal by rememberUpdatedState(totalItems)
    val currentLoading by rememberUpdatedState(isLoadingMore)
    val currentOnLoadMore by rememberUpdatedState(onLoadMore)
    val currentOnFirstVisible by rememberUpdatedState(onFirstVisibleIndexChange)

    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo.visibleItemsInfo
            val first = info.firstOrNull()?.index ?: -1
            val last = info.lastOrNull()?.index ?: -1
            val total = currentTotal
            val shouldLoad = total > 0 && !currentLoading && last >= total - LOAD_MORE_THRESHOLD
            first to shouldLoad
        }.distinctUntilChanged().collect { (first, shouldLoad) ->
            if (first >= 0) currentOnFirstVisible(first)
            if (shouldLoad) currentOnLoadMore()
        }
    }
    LaunchedEffect(totalItems, isLoadingMore) {
        val total = currentTotal
        if (total > 0 && !isLoadingMore) {
            val last =
                listState.layoutInfo.visibleItemsInfo
                    .lastOrNull()
                    ?.index ?: -1
            if (last >= total - LOAD_MORE_THRESHOLD) {
                onLoadMore()
            }
        }
    }
}
