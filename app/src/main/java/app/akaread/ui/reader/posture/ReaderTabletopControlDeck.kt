package app.akaread.ui.reader.posture

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.presentation.reader.ReaderSeekBar

@Composable
fun ReaderTabletopControlDeck(
    deckHeight: Dp,
    title: String,
    subtitle: String?,
    seekProgress: Float,
    seekTotalPages: Int,
    leftPageText: String?,
    rightPageText: String?,
    hasMultiplePages: Boolean,
    hasPreviousChapter: Boolean,
    hasNextChapter: Boolean,
    isRtl: Boolean,
    isContinuous: Boolean,
    isPreviousLoading: Boolean,
    isNextLoading: Boolean,
    isLoadingAdjacent: Boolean,
    isAutoScrolling: Boolean,
    isPageBookmarked: Boolean,
    dimmed: Boolean,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit,
    onSeekProgressChange: (Float) -> Unit,
    onSeekProgressFinished: () -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onToggleAutoScroll: () -> Unit,
    onTogglePageBookmark: () -> Unit,
    onOpenChapters: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleDim: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor =
        if (dimmed) {
            Color.Black
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        }

    Surface(
        color = containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier =
            modifier
                .fillMaxWidth()
                .height(deckHeight),
    ) {
        if (dimmed) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                        .clickable(onClick = onToggleDim)
                        .padding(16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.alpha(0.55f),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Visibility,
                        contentDescription = stringResource(R.string.posture_tabletop_show_controls),
                        tint = Color.White,
                    )
                    Text(
                        text = stringResource(R.string.posture_tabletop_tap_to_show),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                    )
                }
            }
            return@Surface
        }

        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier =
                Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(onClick = onToggleDim) {
                    Icon(
                        imageVector = Icons.Filled.VisibilityOff,
                        contentDescription = stringResource(R.string.posture_tabletop_dim_controls),
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .padding(vertical = 8.dp),
            ) {
                val leftAction =
                    if (isContinuous) {
                        onPreviousPage
                    } else if (isRtl) {
                        onNextPage
                    } else {
                        onPreviousPage
                    }
                val rightAction =
                    if (isContinuous) {
                        onNextPage
                    } else if (isRtl) {
                        onPreviousPage
                    } else {
                        onNextPage
                    }
                val leftLabel =
                    when {
                        isContinuous -> stringResource(R.string.posture_keymap_scroll_up)
                        isRtl -> stringResource(R.string.next_page)
                        else -> stringResource(R.string.previous_page)
                    }
                val rightLabel =
                    when {
                        isContinuous -> stringResource(R.string.posture_keymap_scroll_down)
                        isRtl -> stringResource(R.string.previous_page)
                        else -> stringResource(R.string.next_page)
                    }
                val leftIcon: ImageVector =
                    if (isContinuous) {
                        Icons.Filled.KeyboardArrowUp
                    } else {
                        Icons.AutoMirrored.Filled.KeyboardArrowLeft
                    }
                val rightIcon: ImageVector =
                    if (isContinuous) {
                        Icons.Filled.KeyboardArrowDown
                    } else {
                        Icons.AutoMirrored.Filled.KeyboardArrowRight
                    }

                TabletopTurnPad(
                    label = leftLabel,
                    icon = leftIcon,
                    onClick = leftAction,
                    modifier = Modifier.weight(1f),
                )
                TabletopTurnPad(
                    label = rightLabel,
                    icon = rightIcon,
                    onClick = rightAction,
                    modifier = Modifier.weight(1f),
                )
            }

            if (hasMultiplePages || isContinuous) {
                ReaderSeekBar(
                    progress = seekProgress,
                    onProgressChange = onSeekProgressChange,
                    onProgressChangeFinished = onSeekProgressFinished,
                    leftPageText = leftPageText,
                    rightPageText = rightPageText,
                    totalPages = seekTotalPages,
                    isContinuous = isContinuous,
                    onPreviousChapter = onPreviousChapter,
                    onNextChapter = onNextChapter,
                    isPreviousLoading = isPreviousLoading,
                    isNextLoading = isNextLoading,
                    hasPreviousChapter = hasPreviousChapter,
                    hasNextChapter = hasNextChapter,
                    isRtl = isRtl,
                    enabled = !isLoadingAdjacent,
                )
            }

            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
            ) {
                FilledTonalIconToggleButton(
                    checked = isAutoScrolling,
                    onCheckedChange = { onToggleAutoScroll() },
                ) {
                    Icon(
                        imageVector = if (isAutoScrolling) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription =
                            stringResource(
                                if (isAutoScrolling) R.string.pause_auto_scroll else R.string.start_auto_scroll,
                            ),
                    )
                }
                FilledTonalIconToggleButton(
                    checked = isPageBookmarked,
                    onCheckedChange = { onTogglePageBookmark() },
                ) {
                    Icon(
                        imageVector = if (isPageBookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        contentDescription = stringResource(R.string.posture_keymap_bookmark_page),
                    )
                }
                FilledTonalButton(
                    onClick = onOpenChapters,
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.List,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.chapters))
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = stringResource(R.string.settings),
                    )
                }
            }
        }
    }
}

@Composable
private fun TabletopTurnPad(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier.height(64.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(Color.Transparent)
                    .padding(horizontal = 12.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null)
            Spacer(Modifier.size(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
