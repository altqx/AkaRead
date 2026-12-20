package app.akaread.ui.recents.compose

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import app.akaread.R
import app.akaread.data.download.DownloadQueueSort
import app.akaread.presentation.core.components.BulkActionBar
import app.akaread.presentation.core.components.BulkActionItem
import app.akaread.presentation.core.components.SheetDragHandle
import app.akaread.presentation.library.FastListScrollbar
import app.akaread.presentation.recents.DownloadUiState
import app.akaread.presentation.recents.DownloadsSheetContent
import app.akaread.presentation.recents.RecentChapterUiState
import app.akaread.presentation.recents.RecentsScreen
import app.akaread.presentation.recents.RecentsSectionUiState
import app.akaread.presentation.recents.RecentsUiState
import app.akaread.presentation.recents.RecentsViewTab
import app.akaread.ui.main.compose.blurBarBackground
import app.akaread.ui.recents.UpdatesFilterState
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
fun RecentsComposeHost(
    state: RecentsUiState,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    bottomBarHiddenProgressProvider: () -> Float = { 0f },
    nestedScrollConnection: NestedScrollConnection? = null,
    scrollToTopToken: Int,
    activeDownloadMenuKey: String? = null,
    onDismissDownloadMenu: () -> Unit = {},
    onStartDownloadNow: (RecentChapterUiState) -> Unit = {},
    onDeleteDownload: (RecentChapterUiState) -> Unit = {},
    onItemClick: (RecentChapterUiState) -> Unit,
    onItemLongClick: (RecentChapterUiState) -> Unit,
    onCoverClick: (RecentChapterUiState) -> Unit,
    onDownloadClick: (RecentChapterUiState) -> Unit,
    onAddToLibraryClick: ((RecentChapterUiState) -> Unit)? = null,
    onRemoveHistoryClick: (RecentChapterUiState) -> Unit,
    onToggleExtraChapters: (RecentChapterUiState) -> Unit,
    onSubChapterClick: (RecentChapterUiState) -> Unit,
    onSubChapterLongClick: (RecentChapterUiState) -> Unit,
    onSectionFooterClick: (RecentsSectionUiState) -> Unit,
    onTabSelected: (RecentsViewTab) -> Unit,
    onRefresh: () -> Unit,
    onOpenDownloadsSheet: () -> Unit = {},
    onDismissDownloadsSheet: () -> Unit,
    onPauseDownloads: () -> Unit,
    onResumeDownloads: () -> Unit,
    onCancelDownload: (DownloadUiState) -> Unit,
    onDownloadItemClick: (DownloadUiState) -> Unit = {},
    onLoadMore: () -> Unit,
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
    onUpdatesFilterClick: () -> Unit = {},
    onDismissUpdatesFilterSheet: () -> Unit = {},
    onUpdatesFilterChange: (UpdatesFilterState) -> Unit = {},
    onResetUpdatesFilters: () -> Unit = {},
    bulkActions: List<BulkActionItem> = emptyList(),
    onBulkActionClick: (String) -> Unit = {},
) {
    val listState = rememberLazyListState()
    val layoutDirection = LocalLayoutDirection.current
    val density = LocalDensity.current
    val restingBottomDp = contentPadding.calculateBottomPadding()
    val systemNavBottomDp = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
    val navSlideRangePx = with(density) { (restingBottomDp - systemNavBottomDp).coerceAtLeast(0.dp).toPx() }
    val showBulkBar = state.selectionMode && bulkActions.isNotEmpty()
    val showDownloadsPeekBar = !showBulkBar && !state.downloadsSheetVisible
    val extraBottomPadding =
        when {
            showBulkBar -> 80.dp
            showDownloadsPeekBar -> DOWNLOADS_PEEK_BAR_HEIGHT
            else -> 0.dp
        }
    val listContentPadding =
        if (extraBottomPadding > 0.dp) {
            PaddingValues(
                start = contentPadding.calculateStartPadding(layoutDirection),
                top = contentPadding.calculateTopPadding(),
                end = contentPadding.calculateEndPadding(layoutDirection),
                bottom = contentPadding.calculateBottomPadding() + extraBottomPadding,
            )
        } else {
            contentPadding
        }

    val currentOnLoadMore by rememberUpdatedState(onLoadMore)
    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val lastIndex = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            total > 0 && lastIndex >= total - 6
        }.distinctUntilChanged().collect { shouldLoadMore ->
            if (shouldLoadMore) {
                currentOnLoadMore()
            }
        }
    }

    LaunchedEffect(scrollToTopToken) {
        if (scrollToTopToken > 0 && listState.layoutInfo.totalItemsCount > 0) {
            listState.animateScrollToItem(0)
        }
    }

    val blurState: HazeState? = null

    Box(modifier = Modifier.fillMaxSize()) {
        RecentsScreen(
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = listContentPadding,
            nestedScrollConnection = nestedScrollConnection,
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
            onTabSelected = onTabSelected,
            onRefresh = onRefresh,
            onDismissDownloadsSheet = onDismissDownloadsSheet,
            onPauseDownloads = onPauseDownloads,
            onResumeDownloads = onResumeDownloads,
            onCancelDownload = onCancelDownload,
            onDownloadItemClick = onDownloadItemClick,
            showTabs = false,
            listState = listState,
            onSwipeMarkRead = onSwipeMarkRead,
            onClearQueueClick = onClearQueueClick,
            onForceBypassClick = onForceBypassClick,
            forceBypassEnabled = forceBypassEnabled,
            onMoveDownloadToTop = onMoveDownloadToTop,
            onMoveDownloadToBottom = onMoveDownloadToBottom,
            onMoveSeriesToTop = onMoveSeriesToTop,
            onMoveSeriesToBottom = onMoveSeriesToBottom,
            onCancelSeries = onCancelSeries,
            onReorderDownloads = onReorderDownloads,
            onSortDownloads = onSortDownloads,
            onDismissUpcomingSheet = onDismissUpcomingSheet,
            onUpcomingMangaClick = onUpcomingMangaClick,
            onUpdatesFilterClick = onUpdatesFilterClick,
            onDismissUpdatesFilterSheet = onDismissUpdatesFilterSheet,
            onUpdatesFilterChange = onUpdatesFilterChange,
            onResetUpdatesFilters = onResetUpdatesFilters,
        )
        FastListScrollbar(
            listState = listState,
            topPadding = contentPadding.calculateTopPadding(),
            bottomPadding = listContentPadding.calculateBottomPadding(),
        )
        DownloadsPeekBar(
            visible = showDownloadsPeekBar,
            queueCount = state.downloads.size,
            isPaused = state.downloadsPaused,
            bottomBackingHeight = restingBottomDp,
            navSlideRangePx = navSlideRangePx,
            bottomBarHiddenProgressProvider = bottomBarHiddenProgressProvider,
            onClick = onOpenDownloadsSheet,
            onTogglePause = if (state.downloadsPaused) onResumeDownloads else onPauseDownloads,
            blurState = blurState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
        AnimatedVisibility(
            visible = state.downloadsSheetVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismissDownloadsSheet,
                        ),
            )
        }
        DownloadsDockSheet(
            visible = state.downloadsSheetVisible,
            blurState = blurState,
            bottomContentPadding = restingBottomDp,
            onDismiss = onDismissDownloadsSheet,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(top = contentPadding.calculateTopPadding()),
        ) {
            DownloadsSheetContent(
                downloads = state.downloads,
                isPaused = state.downloadsPaused,
                isIndexingDownloads = state.isIndexingDownloads,
                onPauseClick = onPauseDownloads,
                onResumeClick = onResumeDownloads,
                onCancelDownload = onCancelDownload,
                onCancelSeries = onCancelSeries,
                onDownloadClick = onDownloadItemClick,
                onClearQueueClick = onClearQueueClick,
                onForceBypassClick = onForceBypassClick,
                forceBypassEnabled = forceBypassEnabled,
                onMoveToTop = onMoveDownloadToTop,
                onMoveToBottom = onMoveDownloadToBottom,
                onMoveSeriesToTop = onMoveSeriesToTop,
                onMoveSeriesToBottom = onMoveSeriesToBottom,
                onReorder = onReorderDownloads,
                onSort = onSortDownloads,
            )
        }
        BulkActionBar(
            visible = showBulkBar,
            actions = bulkActions,
            onActionClick = onBulkActionClick,
            blurState = blurState,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = contentPadding.calculateBottomPadding()),
        )
    }
}

private val DOWNLOADS_PEEK_BAR_HEIGHT = 56.dp

@Composable
private fun DownloadsPeekBar(
    visible: Boolean,
    queueCount: Int,
    isPaused: Boolean,
    bottomBackingHeight: Dp,
    navSlideRangePx: Float,
    bottomBarHiddenProgressProvider: () -> Float,
    onClick: () -> Unit,
    onTogglePause: () -> Unit,
    blurState: HazeState?,
    modifier: Modifier = Modifier,
) {
    val peekShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val dragThresholdPx = with(LocalDensity.current) { 24.dp.toPx() }
    val currentOnClick by rememberUpdatedState(onClick)

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { it },
        exit = fadeOut() + slideOutVertically { it },
        modifier =
            modifier.graphicsLayer {
                translationY = navSlideRangePx * bottomBarHiddenProgressProvider().coerceIn(0f, 1f)
            },
    ) {
        Surface(
            shape = peekShape,
            color = if (blurState != null) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 0.dp,
            shadowElevation = if (blurState != null) 0.dp else 4.dp,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(DOWNLOADS_PEEK_BAR_HEIGHT + bottomBackingHeight)
                    .clip(peekShape)
                    .blurBarBackground(
                        blurState = blurState,
                        tint = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f),
                        blurRadius = 18.dp,
                    ).drawWithCache {
                        val strokePx = 0.75.dp.toPx()
                        val half = strokePx / 2f
                        val radius = 24.dp.toPx()
                        val diameter = radius * 2f
                        val borderPath =
                            Path().apply {
                                moveTo(half, size.height)
                                lineTo(half, half + radius)
                                arcTo(
                                    rect = Rect(half, half, half + diameter, half + diameter),
                                    startAngleDegrees = 180f,
                                    sweepAngleDegrees = 90f,
                                    forceMoveTo = false,
                                )
                                lineTo(size.width - half - radius, half)
                                arcTo(
                                    rect = Rect(size.width - half - diameter, half, size.width - half, half + diameter),
                                    startAngleDegrees = 270f,
                                    sweepAngleDegrees = 90f,
                                    forceMoveTo = false,
                                )
                                lineTo(size.width - half, size.height)
                            }
                        onDrawWithContent {
                            drawContent()
                            drawPath(
                                path = borderPath,
                                color = borderColor,
                                style = Stroke(width = strokePx),
                            )
                        }
                    }.pointerInput(dragThresholdPx) {
                        var dragged = 0f
                        var triggered = false
                        detectVerticalDragGestures(
                            onDragStart = {
                                dragged = 0f
                                triggered = false
                            },
                            onVerticalDrag = { change, dragAmount ->
                                if (triggered) return@detectVerticalDragGestures
                                dragged += dragAmount
                                if (dragged < -dragThresholdPx) {
                                    triggered = true
                                    change.consume()
                                    currentOnClick()
                                }
                            },
                        )
                    }.clickable(onClick = onClick),
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(DOWNLOADS_PEEK_BAR_HEIGHT),
                ) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(width = 36.dp, height = 4.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f)),
                    )
                }
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(start = 16.dp, end = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector =
                                when {
                                    queueCount == 0 -> Icons.Rounded.Download
                                    isPaused -> Icons.Rounded.Pause
                                    else -> Icons.Rounded.Downloading
                                },
                            contentDescription = null,
                            tint =
                                if (queueCount == 0 || isPaused) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = stringResource(R.string.download_queue),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (queueCount > 0) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier =
                                    Modifier
                                        .heightIn(min = 22.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                        .padding(horizontal = 8.dp, vertical = 1.dp),
                            ) {
                                Text(
                                    text = queueCount.toString(),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                            if (isPaused) {
                                Text(
                                    text = stringResource(R.string.paused),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (queueCount > 0) {
                        IconButton(
                            onClick = onTogglePause,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                contentDescription = stringResource(if (isPaused) R.string.resume else R.string.pause),
                                tint =
                                    if (isPaused) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun DownloadsDockSheet(
    visible: Boolean,
    blurState: HazeState?,
    bottomContentPadding: Dp,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    val dismissThresholdPx = with(LocalDensity.current) { 32.dp.toPx() }
    val currentOnDismiss by rememberUpdatedState(onDismiss)

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { it },
        exit = fadeOut() + slideOutVertically { it },
        modifier = modifier,
    ) {
        Surface(
            shape = sheetShape,
            color = if (blurState != null) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 0.dp,
            shadowElevation = if (blurState != null) 0.dp else 8.dp,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(sheetShape)
                    .blurBarBackground(
                        blurState = blurState,
                        tint = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.9f),
                        blurRadius = 20.dp,
                    ).drawWithCache {
                        val strokePx = 0.75.dp.toPx()
                        val half = strokePx / 2f
                        val radius = 28.dp.toPx()
                        val diameter = radius * 2f
                        val borderPath =
                            Path().apply {
                                moveTo(half, size.height)
                                lineTo(half, half + radius)
                                arcTo(
                                    rect = Rect(half, half, half + diameter, half + diameter),
                                    startAngleDegrees = 180f,
                                    sweepAngleDegrees = 90f,
                                    forceMoveTo = false,
                                )
                                lineTo(size.width - half - radius, half)
                                arcTo(
                                    rect = Rect(size.width - half - diameter, half, size.width - half, half + diameter),
                                    startAngleDegrees = 270f,
                                    sweepAngleDegrees = 90f,
                                    forceMoveTo = false,
                                )
                                lineTo(size.width - half, size.height)
                            }
                        onDrawWithContent {
                            drawContent()
                            drawPath(
                                path = borderPath,
                                color = borderColor,
                                style = Stroke(width = strokePx),
                            )
                        }
                    }.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .pointerInput(dismissThresholdPx) {
                                var dragged = 0f
                                var triggered = false
                                detectVerticalDragGestures(
                                    onDragStart = {
                                        dragged = 0f
                                        triggered = false
                                    },
                                    onVerticalDrag = { change, dragAmount ->
                                        if (triggered) return@detectVerticalDragGestures
                                        dragged += dragAmount
                                        if (dragged > dismissThresholdPx) {
                                            triggered = true
                                            change.consume()
                                            currentOnDismiss()
                                        }
                                    },
                                )
                            },
                    contentAlignment = Alignment.Center,
                ) {
                    SheetDragHandle()
                }
                Box(modifier = Modifier.fillMaxWidth().padding(bottom = bottomContentPadding)) {
                    content()
                }
            }
        }
    }
}
