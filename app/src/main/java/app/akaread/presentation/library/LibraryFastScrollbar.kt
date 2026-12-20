package app.akaread.presentation.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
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
import dev.chrisbanes.haze.HazeState
import app.akaread.ui.main.compose.blurBarBackground
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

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
    val metrics by remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            val firstSize = info.visibleItemsInfo.firstOrNull()?.size?.coerceAtLeast(1) ?: 1
            val firstProgress = (listState.firstVisibleItemScrollOffset.toFloat() / firstSize).coerceIn(0f, 1f)
            FastScrollMetrics(
                total = info.totalItemsCount,
                visible = info.visibleItemsInfo.size,
                first = listState.firstVisibleItemIndex,
                firstItemProgress = firstProgress,
                canForward = listState.canScrollForward,
                canBackward = listState.canScrollBackward,
                scrolling = listState.isScrollInProgress,
            )
        }
    }
    val scrollTargets = remember { Channel<Int>(Channel.CONFLATED) }
    LaunchedEffect(listState) {
        for (target in scrollTargets) {
            listState.scrollToItem(target)
        }
    }
    LibraryFastScrollbar(
        totalItemsCount = metrics.total,
        visibleItemsCount = metrics.visible,
        firstVisibleItemIndex = metrics.first,
        firstItemProgress = metrics.firstItemProgress,
        canScrollForward = metrics.canForward,
        canScrollBackward = metrics.canBackward,
        isScrolling = metrics.scrolling,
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
fun FastGridScrollbar(
    gridState: LazyGridState,
    topPadding: Dp,
    bottomPadding: Dp,
    labelForIndex: (Int) -> String = { "" },
    onDraggingChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
    blurState: HazeState? = null,
) {
    val metrics by remember(gridState) {
        derivedStateOf {
            val info = gridState.layoutInfo
            val firstSize = info.visibleItemsInfo.firstOrNull()?.size?.height?.coerceAtLeast(1) ?: 1
            val firstProgress = (gridState.firstVisibleItemScrollOffset.toFloat() / firstSize).coerceIn(0f, 1f)
            FastScrollMetrics(
                total = info.totalItemsCount,
                visible = info.visibleItemsInfo.size,
                first = gridState.firstVisibleItemIndex,
                firstItemProgress = firstProgress,
                canForward = gridState.canScrollForward,
                canBackward = gridState.canScrollBackward,
                scrolling = gridState.isScrollInProgress,
            )
        }
    }
    val scrollTargets = remember { Channel<Int>(Channel.CONFLATED) }
    LaunchedEffect(gridState) {
        for (target in scrollTargets) {
            gridState.scrollToItem(target)
        }
    }
    LibraryFastScrollbar(
        totalItemsCount = metrics.total,
        visibleItemsCount = metrics.visible,
        firstVisibleItemIndex = metrics.first,
        firstItemProgress = metrics.firstItemProgress,
        canScrollForward = metrics.canForward,
        canScrollBackward = metrics.canBackward,
        isScrolling = metrics.scrolling,
        topPadding = topPadding,
        bottomPadding = bottomPadding,
        labelForIndex = labelForIndex,
        onScrollToIndex = { target -> scrollTargets.trySend(target) },
        onDraggingChanged = onDraggingChanged,
        modifier = modifier,
        blurState = blurState,
    )
}

private data class FastScrollMetrics(
    val total: Int,
    val visible: Int,
    val first: Int,
    val firstItemProgress: Float,
    val canForward: Boolean,
    val canBackward: Boolean,
    val scrolling: Boolean,
)

@Composable
fun LibraryFastScrollbar(
    totalItemsCount: Int,
    visibleItemsCount: Int,
    firstVisibleItemIndex: Int,
    canScrollForward: Boolean,
    canScrollBackward: Boolean,
    isScrolling: Boolean,
    topPadding: Dp,
    bottomPadding: Dp,
    labelForIndex: (Int) -> String,
    onScrollToIndex: (Int) -> Unit,
    onDraggingChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    blurState: HazeState? = null,
    firstItemProgress: Float = 0f,
) {
    val isScrollable = totalItemsCount > 1 && (canScrollForward || canScrollBackward)
    if (!isScrollable) return

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var dragAnchorHitBoxTopPx by remember { mutableFloatStateOf(0f) }
    var thumbVisible by remember { mutableStateOf(false) }
    var activeLabel by remember { mutableStateOf("") }
    var smoothedVisible by remember(totalItemsCount) {
        mutableFloatStateOf(visibleItemsCount.coerceAtLeast(1).toFloat())
    }

    val currentTotal by rememberUpdatedState(totalItemsCount)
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

    LaunchedEffect(visibleItemsCount, isDragging) {
        if (!isDragging && visibleItemsCount > 0) {
            smoothedVisible += (visibleItemsCount.toFloat() - smoothedVisible) * 0.12f
        }
    }

    val effectiveMaxScroll = (totalItemsCount.toFloat() - smoothedVisible).coerceAtLeast(1f)
    val rawScrollFraction =
        when {
            !canScrollBackward -> 0f
            !canScrollForward -> 1f
            else -> ((firstVisibleItemIndex + firstItemProgress.coerceIn(0f, 1f)) / effectiveMaxScroll).coerceIn(0f, 1f)
        }
    val scrollFraction by animateFloatAsState(
        targetValue = if (isDragging) dragFraction else rawScrollFraction,
        animationSpec =
            if (isDragging) {
                snap()
            } else {
                spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
            },
        label = "fastScrollFraction",
    )

    val thumbWidth by animateDpAsState(
        targetValue = if (isDragging) 7.dp else 4.dp,
        label = "fastScrollThumbWidth",
    )
    val thumbHeight by animateDpAsState(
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
        val thumbHeightPx = with(density) { thumbHeight.toPx() }
        val usableTrackPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
        val restingUsableTrackPx = (trackHeightPx - restingThumbHeightPx).coerceAtLeast(1f)
        val thumbOffsetPx = (scrollFraction * usableTrackPx).roundToInt()

        val hitPadDp = 20.dp
        val hitPadPx = with(density) { hitPadDp.toPx() }
        val hitBoxHeightDp = 88.dp
        val hitBoxHeightPx = with(density) { hitBoxHeightDp.toPx() }
        val maxHitBoxY = (trackHeightPx - hitBoxHeightPx).coerceAtLeast(0f)
        val restingHitBoxTopPx = (thumbOffsetPx - hitPadPx).coerceIn(0f, maxHitBoxY)

        val currentTrackHeightPx by rememberUpdatedState(trackHeightPx)
        val currentUsableTrackPx by rememberUpdatedState(restingUsableTrackPx)
        val currentThumbHeightPx by rememberUpdatedState(thumbHeightPx)
        val currentThumbOffsetPx by rememberUpdatedState(thumbOffsetPx)
        val currentRestingHitBoxTopPx by rememberUpdatedState(restingHitBoxTopPx)
        val currentScrollFraction by rememberUpdatedState(scrollFraction)

        fun indexForFraction(fraction: Float): Int {
            val lastIndex = (currentTotal - 1).coerceAtLeast(0)
            return (fraction.coerceIn(0f, 1f) * lastIndex).roundToInt().coerceIn(0, lastIndex)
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
                        val bubbleOffsetY =
                            (thumbOffsetPx + (thumbHeightPx / 2f).roundToInt() - with(density) { 22.dp.roundToPx() })
                                .coerceIn(0, (currentTrackHeightPx - with(density) { 44.dp.toPx() }).roundToInt().coerceAtLeast(0))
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
                    .offset { IntOffset(0, thumbOffsetPx) },
        ) {
            Box(
                modifier =
                    Modifier
                        .width(thumbWidth)
                        .height(thumbHeight)
                        .clip(CircleShape)
                        .background(thumbColor),
            )
        }

        if (thumbVisible || isDragging) {
            val touchSlopPx = with(density) { 4.dp.toPx() }
            val activeHitBoxTopPx = if (isDragging) dragAnchorHitBoxTopPx else restingHitBoxTopPx

            Box(
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset { IntOffset(0, activeHitBoxTopPx.roundToInt()) }
                        .width(36.dp)
                        .height(hitBoxHeightDp)
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = true)
                                val anchorTop = currentRestingHitBoxTopPx
                                val downYInTrack = anchorTop + down.position.y
                                val grabOffsetY = (downYInTrack - currentThumbOffsetPx).coerceIn(0f, currentThumbHeightPx)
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
                                            dragFraction = currentScrollFraction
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
                                                dragFraction = currentScrollFraction
                                                isDragging = true
                                                currentOnDraggingChanged(true)
                                            } else {
                                                continue
                                            }
                                        }
                                        val trackUsable = currentUsableTrackPx.coerceAtLeast(1f)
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
