package app.akaread.presentation.manga

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import app.akaread.R
import app.akaread.data.preference.ChapterSwipeAction
import app.akaread.presentation.core.components.AkaDropdownMenu
import app.akaread.presentation.core.components.AkaDropdownMenuItem
import app.akaread.util.compose.AppComposeTheme

private val DOWNLOAD_MENU_STATES =
    setOf(
        ChapterDownloadUiState.Pending,
        ChapterDownloadUiState.Queued,
        ChapterDownloadUiState.Downloading,
        ChapterDownloadUiState.Downloaded,
    )

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ChapterDownloadButton(
    state: ChapterDownloadUiState,
    modifier: Modifier = Modifier,
    progress: Float = 0f,
    onClick: (() -> Unit)? = null,
    onMenuAction: ((ChapterDownloadMenuAction) -> Unit)? = null,
    accentColor: Color? = null,
    contentDescription: String? = null,
) {
    val accent = accentColor ?: MaterialTheme.colorScheme.primary
    val onAccent = accent.contentColorForBackground()
    val hasMenu = onMenuAction != null && state in DOWNLOAD_MENU_STATES
    var menuExpanded by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val strokePx = with(density) { 2.2.dp.toPx() }
    val ringStroke = remember(strokePx) { Stroke(width = strokePx, cap = StrokeCap.Round) }

    val description =
        contentDescription
            ?: stringResource(
                when (state) {
                    ChapterDownloadUiState.Downloaded -> R.string.downloaded
                    ChapterDownloadUiState.Checked -> R.string.selection
                    ChapterDownloadUiState.Error -> R.string.cancel
                    else -> R.string.download
                },
            )
    Box(
        modifier =
            modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(enabled = onClick != null || hasMenu) {
                    if (hasMenu) {
                        menuExpanded = true
                    } else {
                        onClick?.invoke()
                    }
                },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = state,
            transitionSpec = {
                val enter =
                    if (targetState == ChapterDownloadUiState.Downloaded ||
                        targetState == ChapterDownloadUiState.Checked
                    ) {
                        scaleIn(
                            initialScale = 0.65f,
                            animationSpec =
                                spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMedium,
                                ),
                        ) + fadeIn(tween(180))
                    } else {
                        scaleIn(initialScale = 0.82f, animationSpec = tween(160)) + fadeIn(tween(160))
                    }
                val exit = scaleOut(targetScale = 0.78f, animationSpec = tween(110)) + fadeOut(tween(110))
                enter togetherWith exit
            },
            contentAlignment = Alignment.Center,
            label = "chapterDownloadButtonState",
        ) { targetState ->
            when (targetState) {
                ChapterDownloadUiState.NotDownloaded -> {
                    Box(
                        modifier =
                            Modifier
                                .size(28.dp)
                                .border(1.5.dp, accent, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ArrowDownward,
                            contentDescription = description,
                            tint = accent,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                ChapterDownloadUiState.Downloaded -> {
                    Box(
                        modifier =
                            Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.85f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = description,
                            tint = onAccent,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
                ChapterDownloadUiState.Checked -> {
                    val selectionColor = MaterialTheme.colorScheme.primary
                    val onSelectionColor = selectionColor.contentColorForBackground()
                    Box(
                        modifier =
                            Modifier
                                .size(32.dp)
                                .border(2.dp, selectionColor, CircleShape)
                                .padding(3.dp)
                                .clip(CircleShape)
                                .background(selectionColor),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = description,
                            tint = onSelectionColor,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                ChapterDownloadUiState.Error -> {
                    Box(
                        modifier =
                            Modifier
                                .size(28.dp)
                                .border(1.5.dp, MaterialTheme.colorScheme.error, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = description,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
                ChapterDownloadUiState.Pending -> {
                    val pulse = rememberInfiniteTransition(label = "pendingPulse")
                    val iconAlpha by pulse.animateFloat(
                        initialValue = 1f,
                        targetValue = 0.4f,
                        animationSpec =
                            infiniteRepeatable(
                                animation = tween(durationMillis = 800),
                                repeatMode = RepeatMode.Reverse,
                            ),
                        label = "pendingIconAlpha",
                    )
                    Box(
                        modifier =
                            Modifier
                                .size(28.dp)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.HourglassEmpty,
                            contentDescription = description,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp).graphicsLayer { alpha = iconAlpha },
                        )
                    }
                }
                ChapterDownloadUiState.Queued -> {
                    Box(contentAlignment = Alignment.Center) {
                        CircularWavyProgressIndicator(
                            modifier = Modifier.size(30.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            trackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f),
                            stroke = ringStroke,
                            trackStroke = ringStroke,
                            wavelength = 10.dp,
                            amplitude = 0.5f,
                        )
                        Icon(
                            imageVector = Icons.Filled.ArrowDownward,
                            contentDescription = description,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                ChapterDownloadUiState.Downloading -> {
                    val animatedProgress by animateFloatAsState(
                        targetValue = progress.coerceIn(0f, 1f),
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "downloadProgress",
                    )
                    val pulse = rememberInfiniteTransition(label = "downloadingPulse")
                    val arrowAlpha by pulse.animateFloat(
                        initialValue = 1f,
                        targetValue = 0.12f,
                        animationSpec =
                            infiniteRepeatable(
                                animation = tween(durationMillis = 900),
                                repeatMode = RepeatMode.Reverse,
                            ),
                        label = "downloadingArrowAlpha",
                    )
                    Box(contentAlignment = Alignment.Center) {
                        CircularWavyProgressIndicator(
                            progress = { animatedProgress },
                            modifier = Modifier.size(30.dp),
                            color = accent,
                            trackColor = accent.copy(alpha = 0.25f),
                            stroke = ringStroke,
                            trackStroke = ringStroke,
                            wavelength = 10.dp,
                            amplitude = { 0.5f },
                        )
                        Icon(
                            imageVector = Icons.Filled.ArrowDownward,
                            contentDescription = description,
                            tint = accent,
                            modifier = Modifier.size(14.dp).graphicsLayer { alpha = arrowAlpha },
                        )
                    }
                }
            }
        }
        if (hasMenu) {
            AkaDropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                if (state == ChapterDownloadUiState.Pending) {
                    AkaDropdownMenuItem(
                        text = stringResource(R.string.finding_downloads),
                        enabled = false,
                        onClick = {},
                    )
                } else {
                    if (state == ChapterDownloadUiState.Queued) {
                        AkaDropdownMenuItem(
                            text = stringResource(R.string.start_downloading_now),
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onMenuAction?.invoke(ChapterDownloadMenuAction.START_NOW)
                            },
                        )
                    }
                    AkaDropdownMenuItem(
                        text =
                            stringResource(
                                if (state == ChapterDownloadUiState.Downloaded) {
                                    R.string.remove_download
                                } else {
                                    R.string.cancel
                                },
                            ),
                        leadingIcon = {
                            Icon(
                                if (state == ChapterDownloadUiState.Downloaded) {
                                    Icons.Filled.Delete
                                } else {
                                    Icons.Filled.Close
                                },
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        destructive = true,
                        onClick = {
                            menuExpanded = false
                            onMenuAction?.invoke(
                                if (state == ChapterDownloadUiState.Downloaded) {
                                    ChapterDownloadMenuAction.DELETE
                                } else {
                                    ChapterDownloadMenuAction.CANCEL
                                },
                            )
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ChapterListItem(
    chapter: ChapterUiState,
    modifier: Modifier = Modifier,
    isFirstInGroup: Boolean = true,
    isLastInGroup: Boolean = true,
    onClick: () -> Unit = {},
    onDownloadClick: () -> Unit = {},
    onDownloadMenuAction: ((ChapterDownloadMenuAction) -> Unit)? = null,
    onLongClick: () -> Unit = {},
    accentColor: Color? = null,
    missingGap: Boolean = chapter.missingGap,
    missingGapText: String? = chapter.missingGapText,
    swipeToEndAction: ChapterSwipeAction = ChapterSwipeAction.DEFAULT_TO_END,
    swipeToStartAction: ChapterSwipeAction = ChapterSwipeAction.DEFAULT_TO_START,
    onSwipeAction: ((ChapterSwipeAction) -> Unit)? = null,
    liveDownloadStates: ChapterDownloadStateHolder? = null,
    liveSelectionStates: ChapterSelectionStateHolder? = null,
) {
    val isSelected = liveSelectionStates?.isSelected(chapter.id) ?: chapter.selected
    val liveDownload =
        liveDownloadStates?.stateFor(
            chapterId = chapter.id,
            fallbackState = chapter.downloadState,
            fallbackProgress = chapter.downloadProgress,
        )
    val effectiveDownloadState =
        if (isSelected) {
            ChapterDownloadUiState.Checked
        } else {
            liveDownload?.state ?: chapter.downloadState
        }
    val effectiveDownloadProgress =
        if (isSelected) {
            0f
        } else {
            liveDownload?.progress ?: chapter.downloadProgress
        }
    val accent = accentColor ?: MaterialTheme.colorScheme.primary
    val onAccent = accent.contentColorForBackground()
    val subtitle =
        listOfNotNull(chapter.dateText, chapter.subtitleText)
            .filter { it.isNotBlank() }
            .joinToString(" • ")

    val topRadius = if (isFirstInGroup) 16.dp else 4.dp
    val bottomRadius = if (isLastInGroup) 16.dp else 4.dp
    val cardShape =
        RoundedCornerShape(
            topStart = topRadius,
            topEnd = topRadius,
            bottomEnd = bottomRadius,
            bottomStart = bottomRadius,
        )

    val effectiveToEnd =
        swipeToEndAction.takeIf {
            onSwipeAction != null &&
                it != ChapterSwipeAction.Disabled &&
                (it != ChapterSwipeAction.Download || chapter.showDownloadButton)
        }
    val effectiveToStart =
        swipeToStartAction.takeIf {
            onSwipeAction != null &&
                it != ChapterSwipeAction.Disabled &&
                (it != ChapterSwipeAction.Download || chapter.showDownloadButton)
        }

    Column(modifier = modifier) {
        if (missingGap && missingGapText != null) {
            MissingChaptersItem(
                text = missingGapText,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (effectiveToEnd == null && effectiveToStart == null) {
            ChapterRowSurface(
                chapter = chapter,
                isSelected = isSelected,
                downloadState = effectiveDownloadState,
                downloadProgress = effectiveDownloadProgress,
                accent = accent,
                subtitle = subtitle,
                cardShape = cardShape,
                onClick = onClick,
                onDownloadClick = onDownloadClick,
                onDownloadMenuAction = onDownloadMenuAction,
                onLongClick = onLongClick,
            )
            return@Column
        }
        val currentToEnd by rememberUpdatedState(effectiveToEnd)
        val currentToStart by rememberUpdatedState(effectiveToStart)
        val currentOnSwipeAction by rememberUpdatedState(onSwipeAction)
        val dismissState =
            rememberSwipeToDismissBoxState(
                confirmValueChange = { value ->
                    when (value) {
                        SwipeToDismissBoxValue.StartToEnd -> {
                            currentToEnd?.let { currentOnSwipeAction?.invoke(it) }
                            false
                        }
                        SwipeToDismissBoxValue.EndToStart -> {
                            currentToStart?.let { currentOnSwipeAction?.invoke(it) }
                            false
                        }
                        SwipeToDismissBoxValue.Settled -> true
                    }
                },
            )
        SwipeToDismissBox(
            state = dismissState,
            enableDismissFromStartToEnd = effectiveToEnd != null,
            enableDismissFromEndToStart = effectiveToStart != null,
            backgroundContent = {
                when (dismissState.dismissDirection) {
                    SwipeToDismissBoxValue.StartToEnd ->
                        effectiveToEnd?.let { action ->
                            ChapterSwipeBackground(
                                action = action,
                                chapter = chapter,
                                downloadState = effectiveDownloadState,
                                accent = accent,
                                onAccent = onAccent,
                                cardShape = cardShape,
                                alignment = Alignment.CenterStart,
                                iconModifier = Modifier.padding(start = 21.dp).size(24.dp),
                            )
                        }
                    SwipeToDismissBoxValue.EndToStart ->
                        effectiveToStart?.let { action ->
                            ChapterSwipeBackground(
                                action = action,
                                chapter = chapter,
                                downloadState = effectiveDownloadState,
                                accent = accent,
                                onAccent = onAccent,
                                cardShape = cardShape,
                                alignment = Alignment.CenterEnd,
                                iconModifier = Modifier.padding(end = 21.dp).size(24.dp),
                            )
                        }
                    SwipeToDismissBoxValue.Settled -> Unit
                }
            },
        ) {
            ChapterRowSurface(
                chapter = chapter,
                isSelected = isSelected,
                downloadState = effectiveDownloadState,
                downloadProgress = effectiveDownloadProgress,
                accent = accent,
                subtitle = subtitle,
                cardShape = cardShape,
                onClick = onClick,
                onDownloadClick = onDownloadClick,
                onDownloadMenuAction = onDownloadMenuAction,
                onLongClick = onLongClick,
            )
        }
    }
}

@Composable
private fun ChapterSwipeBackground(
    action: ChapterSwipeAction,
    chapter: ChapterUiState,
    downloadState: ChapterDownloadUiState,
    accent: Color,
    onAccent: Color,
    cardShape: RoundedCornerShape,
    alignment: Alignment,
    iconModifier: Modifier,
) {
    if (action == ChapterSwipeAction.Disabled) return
    val downloadBg = colorResource(R.color.download)
    val bgColor =
        when (action) {
            ChapterSwipeAction.ToggleBookmark -> accent
            ChapterSwipeAction.ToggleRead -> downloadBg
            ChapterSwipeAction.Download ->
                if (downloadState == ChapterDownloadUiState.Downloaded ||
                    downloadState == ChapterDownloadUiState.Queued ||
                    downloadState == ChapterDownloadUiState.Downloading ||
                    downloadState == ChapterDownloadUiState.Pending
                ) {
                    MaterialTheme.colorScheme.error
                } else {
                    downloadBg
                }
            ChapterSwipeAction.Disabled -> return
        }
    val tint =
        when (action) {
            ChapterSwipeAction.ToggleBookmark -> onAccent
            ChapterSwipeAction.ToggleRead -> bgColor.contentColorForBackground()
            ChapterSwipeAction.Download ->
                if (bgColor == MaterialTheme.colorScheme.error) {
                    MaterialTheme.colorScheme.onError
                } else {
                    bgColor.contentColorForBackground()
                }
            ChapterSwipeAction.Disabled -> return
        }
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 1.5.dp)
                .clip(cardShape)
                .background(bgColor),
        contentAlignment = alignment,
    ) {
        when (action) {
            ChapterSwipeAction.ToggleBookmark ->
                if (chapter.bookmarked) {
                    Icon(
                        painter = painterResource(R.drawable.ic_bookmark_off_24dp),
                        contentDescription = stringResource(R.string.removed_bookmark),
                        tint = tint,
                        modifier = iconModifier,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Bookmark,
                        contentDescription = stringResource(R.string.bookmarked),
                        tint = tint,
                        modifier = iconModifier,
                    )
                }
            ChapterSwipeAction.ToggleRead ->
                Icon(
                    painter =
                        painterResource(
                            if (chapter.read) R.drawable.ic_eye_off_24dp else R.drawable.ic_read_24dp,
                        ),
                    contentDescription =
                        stringResource(
                            if (chapter.read) R.string.mark_as_unread else R.string.mark_as_read,
                        ),
                    tint = tint,
                    modifier = iconModifier,
                )
            ChapterSwipeAction.Download ->
                when (downloadState) {
                    ChapterDownloadUiState.Downloaded ->
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = stringResource(R.string.remove_download),
                            tint = tint,
                            modifier = iconModifier,
                        )
                    ChapterDownloadUiState.Queued,
                    ChapterDownloadUiState.Downloading,
                    ChapterDownloadUiState.Pending,
                    ->
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.cancel),
                            tint = tint,
                            modifier = iconModifier,
                        )
                    else ->
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = stringResource(R.string.download),
                            tint = tint,
                            modifier = iconModifier,
                        )
                }
            ChapterSwipeAction.Disabled -> Unit
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChapterRowSurface(
    chapter: ChapterUiState,
    isSelected: Boolean,
    downloadState: ChapterDownloadUiState,
    downloadProgress: Float,
    accent: Color,
    subtitle: String,
    cardShape: RoundedCornerShape,
    onClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onDownloadMenuAction: ((ChapterDownloadMenuAction) -> Unit)?,
    onLongClick: () -> Unit,
) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val containerColor =
        when {
            isSelected -> accent.copy(alpha = 0.16f)
            isDark -> MaterialTheme.colorScheme.surfaceContainerLow
            else -> MaterialTheme.colorScheme.surfaceContainerLowest
        }
    Surface(
        shape = cardShape,
        color = containerColor,
        border =
            if (isSelected) {
                BorderStroke(1.5.dp, accent)
            } else {
                null
            },
        modifier =
            Modifier
                .padding(horizontal = 10.dp, vertical = 1.5.dp)
                .fillMaxWidth()
                .clip(cardShape)
                .combinedClickable(
                    enabled = chapter.enabled,
                    onClick = onClick,
                    onLongClick = onLongClick,
                ),
    ) {
        var thumbnailFailed by remember(chapter.thumbnailModel) { mutableStateOf(false) }
        val showThumbnail = chapter.showThumbnail && chapter.thumbnailModel != null && !thumbnailFailed
        val isAccessLocked = chapter.contentAccess is ChapterAccessUiState.Locked
        val scheduledAccess = chapter.contentAccess as? ChapterAccessUiState.Scheduled
        val isAccessUnlocked = chapter.contentAccess is ChapterAccessUiState.Unlocked
        val isDimmed = chapter.read || isAccessLocked
        val thumbnailAlpha =
            when {
                isDimmed -> 0.54f
                scheduledAccess != null -> 0.65f
                else -> 1f
            }
        val titleColor =
            when {
                isSelected -> accent
                chapter.read -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.54f)
                isAccessLocked -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.54f)
                scheduledAccess != null -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                chapter.bookmarked -> accent
                else -> MaterialTheme.colorScheme.onSurface
            }
        val subtitleColor =
            when {
                chapter.read -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                isAccessLocked -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.54f)
                scheduledAccess != null -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
        Row(
            modifier =
                Modifier.padding(
                    start = if (showThumbnail) 10.dp else 16.dp,
                    top = if (showThumbnail) 8.dp else 12.dp,
                    bottom = if (showThumbnail) 8.dp else 12.dp,
                    end = 8.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showThumbnail) {
                val thumbnailShape = RoundedCornerShape(10.dp)
                val thumbnailWidth =
                    (48f * chapter.thumbnailAspectRatio.coerceIn(0.67f, 2.0f))
                        .dp
                        .coerceIn(36.dp, 88.dp)
                AsyncImage(
                    model = chapter.thumbnailModel,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onState = { state ->
                        if (state is AsyncImagePainter.State.Error) {
                            thumbnailFailed = true
                        }
                    },
                    modifier =
                        Modifier
                            .size(width = thumbnailWidth, height = 48.dp)
                            .clip(thumbnailShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f),
                                shape = thumbnailShape,
                            ).alpha(thumbnailAlpha),
                )
                Spacer(modifier = Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (chapter.bookmarked) {
                        Icon(
                            imageVector = Icons.Filled.Bookmark,
                            contentDescription = stringResource(R.string.bookmarked),
                            tint = if (chapter.read) accent.copy(alpha = 0.6f) else accent,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = chapter.title,
                        style =
                            MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (chapter.read) FontWeight.Normal else FontWeight.Medium,
                            ),
                        color = titleColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isAccessUnlocked) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Rounded.LockOpen,
                            contentDescription = stringResource(R.string.chapter_unlocked),
                            tint =
                                if (chapter.read) {
                                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.secondary
                                },
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    if (chapter.hasMusic) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color =
                                if (isDimmed) {
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer
                                },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = stringResource(R.string.chapter_has_bgm),
                                tint =
                                    if (isDimmed) {
                                        MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.55f)
                                    } else {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    },
                                modifier =
                                    Modifier
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                        .size(13.dp),
                            )
                        }
                    }
                }
                val hasMetaRow =
                    !chapter.volumeLabel.isNullOrBlank() ||
                        !chapter.languageTag.isNullOrBlank() ||
                        subtitle.isNotBlank() ||
                        scheduledAccess != null
                if (hasMetaRow) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(top = 3.dp),
                    ) {
                        if (!chapter.volumeLabel.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color =
                                    if (isDimmed) {
                                        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    },
                            ) {
                                Text(
                                    text = chapter.volumeLabel,
                                    style =
                                        MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                    color = subtitleColor,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                )
                            }
                        }
                        if (!chapter.languageTag.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color =
                                    if (isDimmed) {
                                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                                    } else {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    },
                            ) {
                                Text(
                                    text = chapter.languageTag,
                                    style =
                                        MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                    color =
                                        if (isDimmed) {
                                            MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.55f)
                                        } else {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        },
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                )
                            }
                        }
                        if (subtitle.isNotBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = subtitleColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                        if (scheduledAccess != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (subtitle.isNotBlank()) {
                                    Text(
                                        text = "• ",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = subtitleColor,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = scheduledAccess.unlockLabel,
                                    tint = subtitleColor,
                                    modifier = Modifier.size(13.dp),
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = scheduledAccess.unlockLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = subtitleColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                if (!chapter.statsText.isNullOrBlank()) {
                    Text(
                        text = chapter.statsText,
                        style = MaterialTheme.typography.labelSmall,
                        color = subtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (!chapter.note.isNullOrBlank()) {
                    var noteExpanded by remember(chapter.id, chapter.note) { mutableStateOf(false) }
                    var noteOverflows by remember(chapter.id, chapter.note) { mutableStateOf(false) }
                    val canToggleNote = noteOverflows || noteExpanded
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier =
                            Modifier
                                .padding(top = 3.dp)
                                .then(
                                    if (canToggleNote) {
                                        Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { noteExpanded = !noteExpanded }
                                    } else {
                                        Modifier
                                    },
                                ),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.EditNote,
                            contentDescription = stringResource(R.string.chapter_note),
                            tint = subtitleColor,
                            modifier = Modifier.padding(top = 1.dp).size(13.dp),
                        )
                        Text(
                            text = chapter.note,
                            style = MaterialTheme.typography.bodySmall,
                            color = subtitleColor,
                            maxLines = if (noteExpanded) Int.MAX_VALUE else 1,
                            overflow = TextOverflow.Ellipsis,
                            onTextLayout = { result ->
                                if (!noteExpanded) {
                                    noteOverflows = result.hasVisualOverflow
                                }
                            },
                        )
                    }
                }
            }
            if (chapter.showDownloadButton) {
                ChapterDownloadButton(
                    state = downloadState,
                    progress = downloadProgress,
                    onClick = onDownloadClick,
                    onMenuAction = onDownloadMenuAction,
                    accentColor = accent,
                )
            } else if (isSelected) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = stringResource(R.string.selection),
                    tint = accent,
                    modifier = Modifier.padding(8.dp).size(24.dp),
                )
            } else if (isAccessLocked) {
                Box(
                    modifier = Modifier.size(40.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = stringResource(R.string.chapter_locked),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.54f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Preview(name = "ChapterListItem", showBackground = true)
@Composable
private fun ChapterListItemPreview() {
    AppComposeTheme {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ChapterListItem(
                chapter =
                    ChapterUiState(
                        id = 1,
                        title = "Chapter 1 - The Real One",
                        dateText = "3 days ago",
                        subtitleText = "Scanlator",
                        bookmarked = true,
                        downloadState = ChapterDownloadUiState.Downloaded,
                        missingGap = true,
                        missingGapText = "Missing 2 chapters",
                    ),
            )
            ChapterListItem(
                chapter =
                    ChapterUiState(
                        id = 2,
                        title = "Chapter 2",
                        dateText = "2 days ago",
                        read = true,
                        downloadState = ChapterDownloadUiState.Downloading,
                        downloadProgress = 0.4f,
                    ),
            )
            ChapterListItem(
                chapter =
                    ChapterUiState(
                        id = 3,
                        title = "Chapter 3",
                        subtitleText = "On page 45 of 60",
                        downloadState = ChapterDownloadUiState.Checked,
                    ),
            )
        }
    }
}

@Preview(name = "ChapterListItem (Night)", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ChapterListItemNightPreview() {
    AppComposeTheme {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ChapterListItem(
                chapter =
                    ChapterUiState(
                        id = 1,
                        title = "Chapter 1 - The Real One",
                        dateText = "3 days ago",
                        subtitleText = "Scanlator",
                        bookmarked = true,
                        downloadState = ChapterDownloadUiState.Downloaded,
                        missingGap = true,
                        missingGapText = "Missing 2 chapters",
                    ),
            )
            ChapterListItem(
                chapter =
                    ChapterUiState(
                        id = 2,
                        title = "Chapter 2",
                        dateText = "2 days ago",
                        read = true,
                        downloadState = ChapterDownloadUiState.Downloading,
                        downloadProgress = 0.4f,
                    ),
            )
            ChapterListItem(
                chapter =
                    ChapterUiState(
                        id = 3,
                        title = "Chapter 3",
                        subtitleText = "On page 45 of 60",
                        downloadState = ChapterDownloadUiState.Checked,
                    ),
            )
        }
    }
}
