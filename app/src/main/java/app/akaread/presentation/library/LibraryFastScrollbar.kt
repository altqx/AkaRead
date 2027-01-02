package app.akaread.presentation.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.akaread.ui.main.compose.blurBarBackground
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

private class LazyScrollbarAdapter(
    val totalItemsCount: () -> Int,
    val visibleItemsCount: () -> Int,
    val canScrollForward: () -> Boolean,
    val canScrollBackward: () -> Boolean,
    val isScrollInProgress: () -> Boolean,
    val middleScrollFraction: (effectiveMaxScroll: Int) -> Float,
    val scrollToItem: suspend (Int) -> Unit,
)

private fun computeScrollFraction(
    firstVisibleIndex: Int,
    firstVisibleOffset: Int,
    firstItemMainAxisSize: Int,
    mainAxisItemSpacing: Int,
    rowScale: Int,
    effectiveMaxScroll: Int,
): Float {
    val firstStride = (firstItemMainAxisSize + mainAxisItemSpacing).coerceAtLeast(1)
    val firstProgress = (firstVisibleOffset.toFloat() / firstStride).coerceIn(0f, 1f)
    return ((firstVisibleIndex + firstProgress * rowScale) / effectiveMaxScroll.toFloat()).coerceIn(0f, 1f)
}

@Composable
fun FastListScrollbar(
    listState: LazyListState,
    topPadding: Dp,
    bottomPadding: Dp,
    labelForIndex: (Int) -> String = { "" },
    onDraggingChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
    blurState: HazeState? = null,
) {
    val adapter =
        remember(listState) {
            LazyScrollbarAdapter(
                totalItemsCount = { listState.layoutInfo.totalItemsCount },
                visibleItemsCount = { listState.layoutInfo.visibleItemsInfo.size },
                canScrollForward = { listState.canScrollForward },
                canScrollBackward = { listState.canScrollBackward },
                isScrollInProgress = { listState.isScrollInProgress },
                middleScrollFraction = { effectiveMaxScroll ->
                    val info = listState.layoutInfo
                    computeScrollFraction(
                        firstVisibleIndex = listState.firstVisibleItemIndex,
                        firstVisibleOffset = listState.firstVisibleItemScrollOffset,
                        firstItemMainAxisSize = info.visibleItemsInfo.firstOrNull()?.size ?: 1,
                        mainAxisItemSpacing = info.mainAxisItemSpacing,
                        rowScale = 1,
                        effectiveMaxScroll = effectiveMaxScroll,
                    )
                },
                scrollToItem = { listState.scrollToItem(it) },
            )
        }
    FastLazyScrollbar(adapter, topPadding, bottomPadding, labelForIndex, onDraggingChanged, modifier, blurState)
}

@Composable
fun FastGridScrollbar(
    gridState: LazyGridState,
    topPadding: Dp,
    bottomPadding: Dp,
    labelForIndex: (Int) -> String = { "" },
    onDraggingChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
    blurState: HazeState? = null,
) {
    val adapter =
        remember(gridState) {
            LazyScrollbarAdapter(
                totalItemsCount = { gridState.layoutInfo.totalItemsCount },
                visibleItemsCount = { gridState.layoutInfo.visibleItemsInfo.size },
                canScrollForward = { gridState.canScrollForward },
                canScrollBackward = { gridState.canScrollBackward },
                isScrollInProgress = { gridState.isScrollInProgress },
                middleScrollFraction = { effectiveMaxScroll ->
                    val info = gridState.layoutInfo
                    val visibleItems = info.visibleItemsInfo
                    val firstItem = visibleItems.firstOrNull()
                    var leadingRowItems = 0
                    if (firstItem != null) {
                        val firstRow = firstItem.row
                        val firstY = firstItem.offset.y
                        for (i in visibleItems.indices) {
                            val item = visibleItems[i]
                            val sameRow = if (firstRow >= 0) item.row == firstRow else item.offset.y == firstY
                            if (sameRow) leadingRowItems++
                        }
                    }
                    computeScrollFraction(
                        firstVisibleIndex = gridState.firstVisibleItemIndex,
                        firstVisibleOffset = gridState.firstVisibleItemScrollOffset,
                        firstItemMainAxisSize = firstItem?.size?.height ?: 1,
                        mainAxisItemSpacing = info.mainAxisItemSpacing,
                        rowScale = leadingRowItems.coerceAtLeast(1),
                        effectiveMaxScroll = effectiveMaxScroll,
                    )
                },
                scrollToItem = { gridState.scrollToItem(it) },
            )
        }
    FastLazyScrollbar(adapter, topPadding, bottomPadding, labelForIndex, onDraggingChanged, modifier, blurState)
}

@Composable
fun FastStaggeredGridScrollbar(
    staggeredState: LazyStaggeredGridState,
    topPadding: Dp,
    bottomPadding: Dp,
    labelForIndex: (Int) -> String = { "" },
    onDraggingChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
    blurState: HazeState? = null,
) {
    val adapter =
        remember(staggeredState) {
            LazyScrollbarAdapter(
                totalItemsCount = { staggeredState.layoutInfo.totalItemsCount },
                visibleItemsCount = { staggeredState.layoutInfo.visibleItemsInfo.size },
                canScrollForward = { staggeredState.canScrollForward },
                canScrollBackward = { staggeredState.canScrollBackward },
                isScrollInProgress = { staggeredState.isScrollInProgress },
                middleScrollFraction = { effectiveMaxScroll ->
                    val info = staggeredState.layoutInfo
                    val visibleItems = info.visibleItemsInfo
                    val firstItem = visibleItems.firstOrNull()
                    var maxLane = 0
                    for (i in visibleItems.indices) {
                        val lane = visibleItems[i].lane
                        if (lane > maxLane) maxLane = lane
                    }
                    val isFullLine =
                        firstItem != null &&
                            info.viewportSize.width > 0 &&
                            firstItem.size.width >= (info.viewportSize.width * 3) / 4
                    computeScrollFraction(
                        firstVisibleIndex = staggeredState.firstVisibleItemIndex,
                        firstVisibleOffset = staggeredState.firstVisibleItemScrollOffset,
                        firstItemMainAxisSize = firstItem?.size?.height ?: 1,
                        mainAxisItemSpacing = info.mainAxisItemSpacing,
                        rowScale = if (isFullLine) 1 else (maxLane + 1),
                        effectiveMaxScroll = effectiveMaxScroll,
                    )
                },
                scrollToItem = { staggeredState.scrollToItem(it) },
            )
        }
    FastLazyScrollbar(adapter, topPadding, bottomPadding, labelForIndex, onDraggingChanged, modifier, blurState)
}

@Composable
private fun FastLazyScrollbar(
    adapter: LazyScrollbarAdapter,
    topPadding: Dp,
    bottomPadding: Dp,
    labelForIndex: (Int) -> String,
    onDraggingChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    blurState: HazeState? = null,
) {
    val isScrollable by remember(adapter) {
        derivedStateOf {
            adapter.totalItemsCount() > 1 &&
                (adapter.canScrollForward() || adapter.canScrollBackward())
        }
    }
    val isScrolling by remember(adapter) {
        derivedStateOf { adapter.isScrollInProgress() }
    }
    val scrollTargets = remember(adapter) { Channel<Int>(Channel.CONFLATED) }
    LaunchedEffect(adapter, scrollTargets) {
        for (target in scrollTargets) {
            adapter.scrollToItem(target)
        }
    }
    val scrollFractionProvider =
        remember(adapter) {
            {
                when {
                    !adapter.canScrollBackward() -> 0f
                    !adapter.canScrollForward() -> 1f
                    else -> {
                        val effectiveMaxScroll = (adapter.totalItemsCount() - adapter.visibleItemsCount()).coerceAtLeast(1)
                        adapter.middleScrollFraction(effectiveMaxScroll)
                    }
                }
            }
        }
    val totalItemsCountProvider = remember(adapter) { { adapter.totalItemsCount() } }
    val effectiveMaxScrollProvider =
        remember(adapter) {
            { (adapter.totalItemsCount() - adapter.visibleItemsCount()).coerceAtLeast(1) }
        }
    LibraryFastScrollbar(
        isScrollable = isScrollable,
        isScrolling = isScrolling,
        scrollFractionProvider = scrollFractionProvider,
        totalItemsCountProvider = totalItemsCountProvider,
        effectiveMaxScrollProvider = effectiveMaxScrollProvider,
        topPadding = topPadding,
        bottomPadding = bottomPadding,
        labelForIndex = labelForIndex,
        onScrollToIndex = { target -> scrollTargets.trySend(target) },
        onDraggingChanged = onDraggingChanged,
        modifier = modifier,
        blurState = blurState,
    )
}

@Composable
fun LibraryFastScrollbar(
    isScrollable: Boolean,
    isScrolling: Boolean,
    scrollFractionProvider: () -> Float,
    totalItemsCountProvider: () -> Int,
    effectiveMaxScrollProvider: () -> Int,
    topPadding: Dp,
    bottomPadding: Dp,
    labelForIndex: (Int) -> String,
    onScrollToIndex: (Int) -> Unit,
    onDraggingChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    blurState: HazeState? = null,
) {
    if (!isScrollable) return

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var dragAnchorHitBoxTopPx by remember { mutableFloatStateOf(0f) }
    var thumbVisible by remember { mutableStateOf(false) }
    var activeLabel by remember { mutableStateOf("") }

    val currentScrollFractionProvider by rememberUpdatedState(scrollFractionProvider)
    val currentTotalItemsCountProvider by rememberUpdatedState(totalItemsCountProvider)
    val currentEffectiveMaxScrollProvider by rememberUpdatedState(effectiveMaxScrollProvider)
    val currentLabelForIndex by rememberUpdatedState(labelForIndex)
    val currentOnScrollToIndex by rememberUpdatedState(onScrollToIndex)
    val currentOnDraggingChanged by rememberUpdatedState(onDraggingChanged)
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    DisposableEffect(Unit) {
        onDispose {
            if (isDragging) {
                currentOnDraggingChanged(false)
            }
        }
    }

    LaunchedEffect(isScrolling, isDragging) {
        if (isScrolling || isDragging) {
            thumbVisible = true
        } else {
            delay(1800L)
            thumbVisible = false
        }
    }

    val thumbWidthState =
        animateDpAsState(
            targetValue = if (isDragging) 7.dp else 4.dp,
            label = "fastScrollThumbWidth",
        )
    val thumbHeightState =
        animateDpAsState(
            targetValue = if (isDragging) 56.dp else 46.dp,
            label = "fastScrollThumbHeight",
        )
    val thumbColor by animateColorAsState(
        targetValue =
            if (isDragging) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.56f)
            },
        label = "fastScrollThumbColor",
    )

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .padding(top = topPadding + 6.dp, bottom = bottomPadding + 6.dp),
    ) {
        val trackHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val restingThumbHeightPx = with(density) { 46.dp.toPx() }
        val restingUsableTrackPx = (trackHeightPx - restingThumbHeightPx).coerceAtLeast(1f)

        val hitPadPx = with(density) { 20.dp.toPx() }
        val hitBoxHeightDp = 88.dp
        val hitBoxHeightPx = with(density) { hitBoxHeightDp.toPx() }
        val maxHitBoxY = (trackHeightPx - hitBoxHeightPx).coerceAtLeast(0f)

        val currentTrackHeightPx by rememberUpdatedState(trackHeightPx)
        val currentRestingUsableTrackPx by rememberUpdatedState(restingUsableTrackPx)
        val currentMaxHitBoxY by rememberUpdatedState(maxHitBoxY)

        fun resolveThumbOffsetPx(
            fraction: Float,
            thumbHeightPx: Float,
            trackPx: Float,
        ): Int {
            val usable = (trackPx - thumbHeightPx).coerceAtLeast(1f)
            return (fraction.coerceIn(0f, 1f) * usable).roundToInt()
        }

        fun indexForFraction(fraction: Float): Int {
            val clamped = fraction.coerceIn(0f, 1f)
            val total = currentTotalItemsCountProvider()
            if (total <= 1) return 0
            if (clamped >= 0.999f) return total - 1
            val maxScroll = currentEffectiveMaxScrollProvider().coerceAtLeast(1)
            return (clamped * maxScroll).roundToInt().coerceIn(0, total - 1)
        }

        fun updateActiveLabelForIndex(targetIndex: Int) {
            val nextLabel = currentLabelForIndex(targetIndex)
            if (nextLabel != activeLabel) {
                activeLabel = nextLabel
                if (nextLabel.isNotEmpty()) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
        }

        fun scrubToFraction(fraction: Float) {
            val clamped = fraction.coerceIn(0f, 1f)
            dragFraction = clamped
            val targetIndex = indexForFraction(clamped)
            currentOnScrollToIndex(targetIndex)
            updateActiveLabelForIndex(targetIndex)
        }

        AnimatedVisibility(
            visible = isDragging && activeLabel.isNotEmpty(),
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(180)),
            modifier =
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 28.dp)
                    .offset {
                        val fraction = if (isDragging) dragFraction else currentScrollFractionProvider()
                        val thumbHeightPx = thumbHeightState.value.toPx()
                        val thumbOffsetPx = resolveThumbOffsetPx(fraction, thumbHeightPx, trackHeightPx)
                        val bubbleOffsetY =
                            (thumbOffsetPx + (thumbHeightPx / 2f).roundToInt() - 22.dp.roundToPx())
                                .coerceIn(0, (trackHeightPx - 44.dp.toPx()).roundToInt().coerceAtLeast(0))
                        IntOffset(0, bubbleOffsetY)
                    },
        ) {
            val bubbleShape =
                RoundedCornerShape(
                    topStart = 20.dp,
                    topEnd = 20.dp,
                    bottomStart = 20.dp,
                    bottomEnd = 4.dp,
                )
            Surface(
                shape = bubbleShape,
                color =
                    if (blurState != null) {
                        Color.Transparent
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shadowElevation = 6.dp,
                tonalElevation = 4.dp,
                modifier =
                    Modifier
                        .clip(bubbleShape)
                        .blurBarBackground(
                            blurState,
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
                            blurRadius = 16.dp,
                        ),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = activeLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = thumbVisible || isDragging,
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(300)),
            modifier =
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 3.dp)
                    .offset {
                        val fraction = if (isDragging) dragFraction else currentScrollFractionProvider()
                        val thumbOffsetPx = resolveThumbOffsetPx(fraction, thumbHeightState.value.toPx(), trackHeightPx)
                        IntOffset(0, thumbOffsetPx)
                    },
        ) {
            Box(
                modifier =
                    Modifier
                        .width(thumbWidthState.value)
                        .height(thumbHeightState.value)
                        .clip(CircleShape)
                        .background(thumbColor),
            )
        }

        if (thumbVisible || isDragging) {
            val touchSlopPx = with(density) { 4.dp.toPx() }

            Box(
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset {
                            val topPx =
                                if (isDragging) {
                                    dragAnchorHitBoxTopPx
                                } else {
                                    val thumbOffsetPx =
                                        resolveThumbOffsetPx(
                                            currentScrollFractionProvider(),
                                            thumbHeightState.value.toPx(),
                                            trackHeightPx,
                                        )
                                    (thumbOffsetPx - hitPadPx).coerceIn(0f, maxHitBoxY)
                                }
                            IntOffset(0, topPx.roundToInt())
                        }
                        .width(36.dp)
                        .height(hitBoxHeightDp)
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = true)
                                val startFraction = currentScrollFractionProvider().coerceIn(0f, 1f)
                                val curThumbHeightPx = with(density) { thumbHeightState.value.toPx() }
                                val curThumbOffsetPx =
                                    resolveThumbOffsetPx(startFraction, curThumbHeightPx, currentTrackHeightPx)
                                val anchorTop = (curThumbOffsetPx - hitPadPx).coerceIn(0f, currentMaxHitBoxY)
                                val downYInTrack = anchorTop + down.position.y
                                val grabOffsetY = (downYInTrack - curThumbOffsetPx).coerceIn(0f, curThumbHeightPx)
                                var started = false
                                try {
                                    while (true) {
                                        val event =
                                            if (!started) {
                                                withTimeoutOrNull(110L) { awaitPointerEvent() }
                                            } else {
                                                awaitPointerEvent()
                                            }
                                        if (event == null) {
                                            started = true
                                            dragAnchorHitBoxTopPx = anchorTop
                                            dragFraction = startFraction
                                            isDragging = true
                                            currentOnDraggingChanged(true)
                                            updateActiveLabelForIndex(indexForFraction(dragFraction))
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            continue
                                        }
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) break
                                        val yInTrack = anchorTop + change.position.y
                                        if (!started) {
                                            val dx = abs(change.position.x - down.position.x)
                                            val dy = abs(yInTrack - downYInTrack)
                                            if (dx > touchSlopPx && dx > dy) {
                                                break
                                            }
                                            if (dy > touchSlopPx) {
                                                started = true
                                                dragAnchorHitBoxTopPx = anchorTop
                                                dragFraction = startFraction
                                                isDragging = true
                                                currentOnDraggingChanged(true)
                                            } else {
                                                continue
                                            }
                                        }
                                        val trackUsable = currentRestingUsableTrackPx.coerceAtLeast(1f)
                                        val newThumbTop = (yInTrack - grabOffsetY).coerceIn(0f, trackUsable)
                                        scrubToFraction(newThumbTop / trackUsable)
                                        change.consume()
                                    }
                                } finally {
                                    if (started) {
                                        isDragging = false
                                        currentOnDraggingChanged(false)
                                    }
                                }
                            }
                        },
            )
        }
    }
}

fun initialBubbleLabel(title: String): String {
    val first = title.trim().firstOrNull() ?: return ""
    return if (first.isLetter()) first.uppercaseChar().toString() else "#"
}
