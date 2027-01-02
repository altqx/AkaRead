package app.akaread.presentation.reader

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.ui.reader.viewer.computeContinuousSeekTarget
import app.akaread.ui.reader.viewer.computeFineScrubScale
import app.akaread.util.compose.AppComposeTheme
import kotlin.math.abs
import kotlin.math.roundToInt

private val EXPRESSIVE_TRACK_THICKNESS = 14.dp
private val EXPRESSIVE_TRACK_OUTER_RADIUS = 7.dp
private val EXPRESSIVE_TRACK_INNER_RADIUS = 2.5.dp
private val EXPRESSIVE_THUMB_GAP = 5.dp
private val EXPRESSIVE_STOP_DOT_RADIUS = 2.dp
private val FINE_SCRUB_THRESHOLD_DP = 56.dp

@Composable
fun ReaderSeekBar(
    progress: Float,
    onProgressChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    currentChapterTitle: String? = null,
    leftPageText: String? = null,
    rightPageText: String? = null,
    totalPages: Int = 1,
    isContinuous: Boolean = false,
    onPreviousChapter: () -> Unit = {},
    onNextChapter: () -> Unit = {},
    onProgressChangeFinished: () -> Unit = {},
    isPreviousLoading: Boolean = false,
    isNextLoading: Boolean = false,
    hasPreviousChapter: Boolean = true,
    hasNextChapter: Boolean = true,
    isRtl: Boolean = false,
    enabled: Boolean = true,
) {
    var isDragging by remember { mutableStateOf(false) }
    var isFineScrubbing by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(progress.coerceIn(0f, 1f)) }
    val sliderValue = if (isDragging) dragValue else progress.coerceIn(0f, 1f)

    val leftAction = if (isRtl) onNextChapter else onPreviousChapter
    val rightAction = if (isRtl) onPreviousChapter else onNextChapter
    val leftLoading = if (isRtl) isNextLoading else isPreviousLoading
    val rightLoading = if (isRtl) isPreviousLoading else isNextLoading
    val leftEnabled = enabled && if (isRtl) hasNextChapter else hasPreviousChapter
    val rightEnabled = enabled && if (isRtl) hasPreviousChapter else hasNextChapter
    val leftDesc = stringResource(if (isRtl) R.string.next_chapter else R.string.previous_chapter)
    val rightDesc = stringResource(if (isRtl) R.string.previous_chapter else R.string.next_chapter)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxWidth(),
    ) {
        AnimatedVisibility(
            visible = isDragging,
            enter = fadeIn() + scaleIn(initialScale = 0.88f),
            exit = fadeOut() + scaleOut(targetScale = 0.88f),
        ) {
            SeekProgressBubble(
                progress = sliderValue,
                totalPages = totalPages,
                isContinuous = isContinuous,
                isFineScrubbing = isFineScrubbing,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        if (currentChapterTitle != null) {
            Text(
                text = currentChapterTitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
            )
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                ReaderChapterButton(
                    isLoading = leftLoading,
                    contentDescription = leftDesc,
                    iconRes = R.drawable.ic_skip_previous_24,
                    onClick = leftAction,
                    enabled = leftEnabled,
                )
                if (leftPageText != null) {
                    Text(
                        text = leftPageText,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.widthIn(min = 32.dp),
                    )
                }
                ExpressiveSeekTrack(
                    value = sliderValue,
                    vertical = false,
                    reversed = isRtl,
                    enabled = enabled,
                    supportFineScrub = isContinuous,
                    isDragging = isDragging,
                    onDragStateChange = { dragging, fine ->
                        isDragging = dragging
                        isFineScrubbing = fine
                    },
                    onValueChange = { value ->
                        val coerced = value.coerceIn(0f, 1f)
                        dragValue = coerced
                        onProgressChange(coerced)
                    },
                    onValueChangeFinished = {
                        isDragging = false
                        isFineScrubbing = false
                        onProgressChangeFinished()
                    },
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(40.dp),
                )
                if (rightPageText != null) {
                    Text(
                        text = rightPageText,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.widthIn(min = 32.dp),
                    )
                }
                ReaderChapterButton(
                    isLoading = rightLoading,
                    contentDescription = rightDesc,
                    iconRes = R.drawable.ic_skip_next_24,
                    onClick = rightAction,
                    enabled = rightEnabled,
                )
            }
        }
    }
}

@Composable
fun ReaderVerticalSeekBar(
    progress: Float,
    onProgressChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    topPageText: String? = null,
    bottomPageText: String? = null,
    totalPages: Int = 1,
    isContinuous: Boolean = true,
    dockLeft: Boolean = false,
    onPreviousChapter: () -> Unit = {},
    onNextChapter: () -> Unit = {},
    onProgressChangeFinished: () -> Unit = {},
    isPreviousLoading: Boolean = false,
    isNextLoading: Boolean = false,
    hasPreviousChapter: Boolean = true,
    hasNextChapter: Boolean = true,
    enabled: Boolean = true,
) {
    var isDragging by remember { mutableStateOf(false) }
    var isFineScrubbing by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(progress.coerceIn(0f, 1f)) }
    val sliderValue = if (isDragging) dragValue else progress.coerceIn(0f, 1f)
    var trackHeightPx by remember { mutableIntStateOf(0) }
    val shape = RoundedCornerShape(28.dp)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier,
    ) {
        if (!dockLeft) {
            VerticalScrubBubbleSlot(
                visible = isDragging,
                progress = sliderValue,
                totalPages = totalPages,
                isContinuous = isContinuous,
                isFineScrubbing = isFineScrubbing,
                trackHeightPx = trackHeightPx,
            )
        }
        Surface(
            modifier =
                Modifier
                    .fillMaxHeight()
                    .width(54.dp),
            shape = shape,
            color = readerChromeContainerColor(),
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 2.dp,
            shadowElevation = 6.dp,
            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(vertical = 8.dp),
            ) {
                ReaderChapterButton(
                    isLoading = isPreviousLoading,
                    contentDescription = stringResource(R.string.previous_chapter),
                    iconRes = R.drawable.ic_skip_previous_24,
                    onClick = onPreviousChapter,
                    enabled = enabled && hasPreviousChapter,
                    iconRotationDegrees = 90f,
                )
                if (topPageText != null) {
                    Text(
                        text = topPageText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
                ExpressiveSeekTrack(
                    value = sliderValue,
                    vertical = true,
                    reversed = false,
                    enabled = enabled,
                    supportFineScrub = isContinuous,
                    isDragging = isDragging,
                    onDragStateChange = { dragging, fine ->
                        isDragging = dragging
                        isFineScrubbing = fine
                    },
                    onValueChange = { value ->
                        val coerced = value.coerceIn(0f, 1f)
                        dragValue = coerced
                        onProgressChange(coerced)
                    },
                    onValueChangeFinished = {
                        isDragging = false
                        isFineScrubbing = false
                        onProgressChangeFinished()
                    },
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .onSizeChanged { trackHeightPx = it.height },
                )
                if (bottomPageText != null) {
                    Text(
                        text = bottomPageText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
                ReaderChapterButton(
                    isLoading = isNextLoading,
                    contentDescription = stringResource(R.string.next_chapter),
                    iconRes = R.drawable.ic_skip_next_24,
                    onClick = onNextChapter,
                    enabled = enabled && hasNextChapter,
                    iconRotationDegrees = 90f,
                )
            }
        }
        if (dockLeft) {
            VerticalScrubBubbleSlot(
                visible = isDragging,
                progress = sliderValue,
                totalPages = totalPages,
                isContinuous = isContinuous,
                isFineScrubbing = isFineScrubbing,
                trackHeightPx = trackHeightPx,
            )
        }
    }
}

@Composable
private fun VerticalScrubBubbleSlot(
    visible: Boolean,
    progress: Float,
    totalPages: Int,
    isContinuous: Boolean,
    isFineScrubbing: Boolean,
    trackHeightPx: Int,
) {
    val offsetYPx =
        if (trackHeightPx > 0) {
            ((progress.coerceIn(0f, 1f) - 0.5f) * (trackHeightPx * 0.85f)).roundToInt()
        } else {
            0
        }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(initialScale = 0.86f),
        exit = fadeOut() + scaleOut(targetScale = 0.86f),
        modifier = Modifier.offset { IntOffset(0, offsetYPx) },
    ) {
        SeekProgressBubble(
            progress = progress,
            totalPages = totalPages,
            isContinuous = isContinuous,
            isFineScrubbing = isFineScrubbing,
        )
    }
}

@Composable
private fun SeekProgressBubble(
    progress: Float,
    totalPages: Int,
    isContinuous: Boolean,
    isFineScrubbing: Boolean,
    modifier: Modifier = Modifier,
) {
    val clamped = progress.coerceIn(0f, 1f)
    val safeTotal = totalPages.coerceAtLeast(1)
    val pageNum =
        if (isContinuous) {
            computeContinuousSeekTarget(safeTotal, clamped).pageIndex + 1
        } else {
            (clamped * (safeTotal - 1)).roundToInt().coerceIn(0, safeTotal - 1) + 1
        }
    val pct = (clamped * 100f).roundToInt()
    val label =
        if (isContinuous) {
            "$pageNum / $safeTotal · $pct%"
        } else {
            "$pageNum / $safeTotal"
        }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shadowElevation = 4.dp,
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
            )
            if (isFineScrubbing) {
                Box(
                    modifier =
                        Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = "0.35×",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpressiveSeekTrack(
    value: Float,
    vertical: Boolean,
    reversed: Boolean,
    enabled: Boolean,
    supportFineScrub: Boolean,
    isDragging: Boolean,
    onDragStateChange: (dragging: Boolean, fineScrub: Boolean) -> Unit,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeColor =
        if (enabled) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        }
    val inactiveColor =
        if (enabled) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f)
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
        }
    val stopDotColor =
        if (enabled) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
        }

    val handleThickness by animateDpAsState(
        targetValue = if (isDragging) 5.5.dp else 4.dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "seekHandleThickness",
    )
    val handleLength by animateDpAsState(
        targetValue = if (isDragging) 34.dp else 28.dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "seekHandleLength",
    )

    val density = LocalDensity.current
    val fineThresholdPx = with(density) { FINE_SCRUB_THRESHOLD_DP.toPx() }
    val currentValue by rememberUpdatedState(value)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)
    val currentOnDragStateChange by rememberUpdatedState(onDragStateChange)
    val currentReversed by rememberUpdatedState(reversed)
    val currentSupportFine by rememberUpdatedState(supportFineScrub)

    Box(
        modifier =
            modifier.pointerInput(enabled, vertical) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val axisLength =
                        (if (vertical) size.height else size.width).toFloat().coerceAtLeast(1f)
                    val downAxis = if (vertical) down.position.y else down.position.x
                    val downPerp = if (vertical) down.position.x else down.position.y
                    var lastAxis = downAxis
                    val rawInitial = (downAxis / axisLength).coerceIn(0f, 1f)
                    var workingValue = if (currentReversed) 1f - rawInitial else rawInitial
                    currentOnDragStateChange(true, false)
                    try {
                        currentOnValueChange(workingValue)

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            val posAxis = if (vertical) change.position.y else change.position.x
                            val posPerp = if (vertical) change.position.x else change.position.y
                            val deltaAxis = posAxis - lastAxis
                            lastAxis = posAxis
                            val perpDist = abs(posPerp - downPerp)
                            val scale =
                                if (currentSupportFine) {
                                    computeFineScrubScale(perpDist, fineThresholdPx)
                                } else {
                                    1f
                                }
                            val fineActive = scale < 0.99f
                            currentOnDragStateChange(true, fineActive)
                            if (deltaAxis != 0f) {
                                val signedDelta = if (currentReversed) -deltaAxis else deltaAxis
                                workingValue =
                                    (workingValue + (signedDelta / axisLength) * scale).coerceIn(0f, 1f)
                                currentOnValueChange(workingValue)
                            }
                            change.consume()
                        }
                    } finally {
                        currentOnFinished()
                    }
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val clamped = currentValue.coerceIn(0f, 1f)
            val trackThickPx = EXPRESSIVE_TRACK_THICKNESS.toPx()
            val outerRadiusPx = EXPRESSIVE_TRACK_OUTER_RADIUS.toPx()
            val innerRadiusPx = EXPRESSIVE_TRACK_INNER_RADIUS.toPx()
            val gapPx = EXPRESSIVE_THUMB_GAP.toPx()
            val handleThickPx = handleThickness.toPx()
            val handleLenPx = handleLength.toPx()
            val stopDotRadiusPx = EXPRESSIVE_STOP_DOT_RADIUS.toPx()
            val halfHandle = handleThickPx / 2f

            if (vertical) {
                val trackLeft = (size.width - trackThickPx) / 2f
                val trackRight = trackLeft + trackThickPx
                val usable = (size.height - handleThickPx).coerceAtLeast(1f)
                val centerY = halfHandle + clamped * usable
                val activeBottom = (centerY - halfHandle - gapPx).coerceAtLeast(0f)
                val inactiveTop = (centerY + halfHandle + gapPx).coerceAtMost(size.height)

                if (activeBottom > 1f) {
                    val path =
                        Path().apply {
                            addRoundRect(
                                RoundRect(
                                    rect = Rect(trackLeft, 0f, trackRight, activeBottom),
                                    topLeft = CornerRadius(outerRadiusPx, outerRadiusPx),
                                    topRight = CornerRadius(outerRadiusPx, outerRadiusPx),
                                    bottomLeft = CornerRadius(innerRadiusPx, innerRadiusPx),
                                    bottomRight = CornerRadius(innerRadiusPx, innerRadiusPx),
                                ),
                            )
                        }
                    drawPath(path, color = activeColor)
                }

                if (size.height - inactiveTop > 1f) {
                    val path =
                        Path().apply {
                            addRoundRect(
                                RoundRect(
                                    rect = Rect(trackLeft, inactiveTop, trackRight, size.height),
                                    topLeft = CornerRadius(innerRadiusPx, innerRadiusPx),
                                    topRight = CornerRadius(innerRadiusPx, innerRadiusPx),
                                    bottomLeft = CornerRadius(outerRadiusPx, outerRadiusPx),
                                    bottomRight = CornerRadius(outerRadiusPx, outerRadiusPx),
                                ),
                            )
                        }
                    drawPath(path, color = inactiveColor)
                    if (size.height - inactiveTop > outerRadiusPx * 2f) {
                        drawCircle(
                            color = stopDotColor,
                            radius = stopDotRadiusPx,
                            center = Offset(size.width / 2f, size.height - outerRadiusPx),
                        )
                    }
                }

                val handleLeft = (size.width - handleLenPx) / 2f
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(handleLeft, centerY - halfHandle),
                    size = Size(handleLenPx, handleThickPx),
                    cornerRadius = CornerRadius(halfHandle, halfHandle),
                )
            } else {
                val trackTop = (size.height - trackThickPx) / 2f
                val trackBottom = trackTop + trackThickPx
                val usable = (size.width - handleThickPx).coerceAtLeast(1f)
                val visualFraction = if (reversed) 1f - clamped else clamped
                val centerX = halfHandle + visualFraction * usable
                val leftEnd = (centerX - halfHandle - gapPx).coerceAtLeast(0f)
                val rightStart = (centerX + halfHandle + gapPx).coerceAtMost(size.width)

                val leftColor = if (reversed) inactiveColor else activeColor
                val rightColor = if (reversed) activeColor else inactiveColor

                if (leftEnd > 1f) {
                    val path =
                        Path().apply {
                            addRoundRect(
                                RoundRect(
                                    rect = Rect(0f, trackTop, leftEnd, trackBottom),
                                    topLeft = CornerRadius(outerRadiusPx, outerRadiusPx),
                                    bottomLeft = CornerRadius(outerRadiusPx, outerRadiusPx),
                                    topRight = CornerRadius(innerRadiusPx, innerRadiusPx),
                                    bottomRight = CornerRadius(innerRadiusPx, innerRadiusPx),
                                ),
                            )
                        }
                    drawPath(path, color = leftColor)
                    if (reversed && leftEnd > outerRadiusPx * 2f) {
                        drawCircle(
                            color = stopDotColor,
                            radius = stopDotRadiusPx,
                            center = Offset(outerRadiusPx, size.height / 2f),
                        )
                    }
                }

                if (size.width - rightStart > 1f) {
                    val path =
                        Path().apply {
                            addRoundRect(
                                RoundRect(
                                    rect = Rect(rightStart, trackTop, size.width, trackBottom),
                                    topLeft = CornerRadius(innerRadiusPx, innerRadiusPx),
                                    bottomLeft = CornerRadius(innerRadiusPx, innerRadiusPx),
                                    topRight = CornerRadius(outerRadiusPx, outerRadiusPx),
                                    bottomRight = CornerRadius(outerRadiusPx, outerRadiusPx),
                                ),
                            )
                        }
                    drawPath(path, color = rightColor)
                    if (!reversed && size.width - rightStart > outerRadiusPx * 2f) {
                        drawCircle(
                            color = stopDotColor,
                            radius = stopDotRadiusPx,
                            center = Offset(size.width - outerRadiusPx, size.height / 2f),
                        )
                    }
                }

                val handleTop = (size.height - handleLenPx) / 2f
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(centerX - halfHandle, handleTop),
                    size = Size(handleThickPx, handleLenPx),
                    cornerRadius = CornerRadius(halfHandle, halfHandle),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReaderChapterButton(
    isLoading: Boolean,
    contentDescription: String,
    iconRes: Int,
    onClick: () -> Unit,
    enabled: Boolean,
    iconRotationDegrees: Float = 0f,
) {
    Box(modifier = Modifier.size(38.dp), contentAlignment = Alignment.Center) {
        if (isLoading) {
            LoadingIndicator(modifier = Modifier.size(26.dp))
        } else {
            IconButton(
                onClick = onClick,
                enabled = enabled,
                modifier =
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(
                            if (enabled) {
                                MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.22f)
                            },
                        ),
            ) {
                Icon(
                    painterResource(iconRes),
                    contentDescription = contentDescription,
                    modifier =
                        Modifier
                            .size(20.dp)
                            .then(
                                if (iconRotationDegrees != 0f) {
                                    Modifier.graphicsLayer { rotationZ = iconRotationDegrees }
                                } else {
                                    Modifier
                                },
                            ),
                )
            }
        }
    }
}

@Preview(name = "Reader seek bar", showBackground = true)
@Composable
private fun ReaderSeekBarPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            ReaderSeekBar(
                progress = 0.35f,
                onProgressChange = {},
                currentChapterTitle = "Chapter 3",
                leftPageText = "1",
                rightPageText = "15",
                totalPages = 15,
            )
        }
    }
}

@Preview(name = "Reader seek bar (Night)", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ReaderSeekBarNightPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            ReaderSeekBar(progress = 0.35f, onProgressChange = {}, totalPages = 15)
        }
    }
}
