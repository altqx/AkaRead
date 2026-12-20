package eu.kanade.tachiyomi.presentation.library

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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import eu.kanade.tachiyomi.ui.main.compose.blurBarBackground
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
internal fun LibraryFastScrollbar(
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
) {
    val isScrollable = totalItemsCount > 1 && (canScrollForward || canScrollBackward)
    if (!isScrollable) return

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var thumbVisible by remember { mutableStateOf(false) }
    var activeLabel by remember { mutableStateOf("") }

    val currentTotal by rememberUpdatedState(totalItemsCount)
    val currentVisible by rememberUpdatedState(visibleItemsCount)
    val currentLabelForIndex by rememberUpdatedState(labelForIndex)
    val currentOnScrollToIndex by rememberUpdatedState(onScrollToIndex)
    val currentOnDraggingChanged by rememberUpdatedState(onDraggingChanged)
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    LaunchedEffect(isScrolling, isDragging) {
        if (isScrolling || isDragging) {
            thumbVisible = true
        } else {
            delay(1400L)
            thumbVisible = false
        }
    }

    val maxScrollIndex = (totalItemsCount - visibleItemsCount).coerceAtLeast(1)
    val scrollFraction =
        if (isDragging) {
            dragFraction
        } else {
            (firstVisibleItemIndex.toFloat() / maxScrollIndex.toFloat()).coerceIn(0f, 1f)
        }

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
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.52f)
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
        val thumbHeightPx = with(density) { thumbHeight.toPx() }
        val usableTrackPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
        val thumbOffsetPx = (scrollFraction * usableTrackPx).roundToInt()

        fun scrubToY(yPx: Float) {
            val fraction = ((yPx - thumbHeightPx / 2f) / usableTrackPx).coerceIn(0f, 1f)
            dragFraction = fraction
            val maxIdx = (currentTotal - currentVisible).coerceAtLeast(1)
            val targetIndex = (fraction * maxIdx).roundToInt().coerceIn(0, (currentTotal - 1).coerceAtLeast(0))
            currentOnScrollToIndex(targetIndex)
            val nextLabel = currentLabelForIndex(targetIndex)
            if (nextLabel != activeLabel) {
                activeLabel = nextLabel
                if (nextLabel.isNotEmpty()) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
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
                                .coerceIn(0, (trackHeightPx - with(density) { 44.dp.toPx() }).roundToInt().coerceAtLeast(0))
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

        Box(
            modifier =
                Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(24.dp)
                    .pointerInput(usableTrackPx) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            isDragging = true
                            currentOnDraggingChanged(true)
                            scrubToY(down.position.y)
                            down.consume()
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    scrubToY(change.position.y)
                                    change.consume()
                                }
                            } finally {
                                isDragging = false
                                currentOnDraggingChanged(false)
                            }
                        }
                    },
        ) {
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
        }
    }
}

internal fun initialBubbleLabel(title: String): String {
    val first = title.trim().firstOrNull() ?: return ""
    return if (first.isLetter()) first.uppercaseChar().toString() else "#"
}
