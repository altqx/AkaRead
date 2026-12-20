package app.akaread.presentation.reader

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.util.compose.AppComposeTheme

@Composable
fun ReaderSeekBar(
    progress: Float,
    onProgressChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    currentChapterTitle: String? = null,
    leftPageText: String? = null,
    rightPageText: String? = null,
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

    Column(modifier = modifier.fillMaxWidth()) {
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
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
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
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.widthIn(min = 36.dp),
                    )
                }
                CompositionLocalProvider(
                    LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                ) {
                    Slider(
                        value = sliderValue,
                        onValueChange = { value ->
                            val coerced = value.coerceIn(0f, 1f)
                            isDragging = true
                            dragValue = coerced
                            onProgressChange(coerced)
                        },
                        onValueChangeFinished = {
                            isDragging = false
                            onProgressChangeFinished()
                        },
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (rightPageText != null) {
                    Text(
                        text = rightPageText,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.widthIn(min = 36.dp),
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
    var dragValue by remember { mutableFloatStateOf(progress.coerceIn(0f, 1f)) }
    val sliderValue = if (isDragging) dragValue else progress.coerceIn(0f, 1f)
    val shape = RoundedCornerShape(28.dp)

    Surface(
        modifier = modifier.width(52.dp),
        shape = shape,
        color = readerChromeContainerColor(),
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 2.dp,
        shadowElevation = 4.dp,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(vertical = 6.dp),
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
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Slider(
                        value = sliderValue,
                        onValueChange = { value ->
                            val coerced = value.coerceIn(0f, 1f)
                            isDragging = true
                            dragValue = coerced
                            onProgressChange(coerced)
                        },
                        onValueChangeFinished = {
                            isDragging = false
                            onProgressChangeFinished()
                        },
                        enabled = enabled,
                        modifier =
                            Modifier
                                .graphicsLayer {
                                    rotationZ = 90f
                                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                                }.layout { measurable, constraints ->
                                    val placeable =
                                        measurable.measure(
                                            Constraints(
                                                minWidth = constraints.minHeight,
                                                maxWidth = constraints.maxHeight,
                                                minHeight = constraints.minWidth,
                                                maxHeight = constraints.maxWidth,
                                            ),
                                        )
                                    layout(placeable.height, placeable.width) {
                                        placeable.place(
                                            x = (placeable.height - placeable.width) / 2,
                                            y = (placeable.width - placeable.height) / 2,
                                        )
                                    }
                                }.height(48.dp),
                    )
                }
            }
            if (bottomPageText != null) {
                Text(
                    text = bottomPageText,
                    style = MaterialTheme.typography.labelMedium,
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
    Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
        if (isLoading) {
            LoadingIndicator(modifier = Modifier.size(28.dp))
        } else {
            IconButton(onClick = onClick, enabled = enabled) {
                Icon(
                    painterResource(iconRes),
                    contentDescription = contentDescription,
                    modifier =
                        if (iconRotationDegrees != 0f) {
                            Modifier.graphicsLayer { rotationZ = iconRotationDegrees }
                        } else {
                            Modifier
                        },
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
            )
        }
    }
}

@Preview(name = "Reader seek bar (Night)", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ReaderSeekBarNightPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            ReaderSeekBar(progress = 0.35f, onProgressChange = {})
        }
    }
}
