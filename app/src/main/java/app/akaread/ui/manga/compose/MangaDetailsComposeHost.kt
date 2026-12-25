package app.akaread.ui.manga.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import app.akaread.R
import app.akaread.data.preference.ChapterSwipeAction
import app.akaread.presentation.core.components.BulkActionBar
import app.akaread.presentation.core.components.BulkActionItem
import app.akaread.presentation.manga.ChapterDownloadMenuAction
import app.akaread.presentation.manga.ChapterDownloadStateHolder
import app.akaread.presentation.manga.ChapterSelectionStateHolder
import app.akaread.presentation.manga.ChapterUiState
import app.akaread.presentation.manga.CoverMenuAction
import app.akaread.presentation.manga.MangaDetailsScreen
import app.akaread.presentation.manga.MangaDetailsUiState
import app.akaread.presentation.manga.RelatedMangaCardUiState
import app.akaread.presentation.manga.ReleaseScheduleDialog
import app.akaread.presentation.manga.TagMenuAction
import app.akaread.presentation.manga.TextMenuAction
import app.akaread.ui.main.compose.MainShellState
import app.akaread.ui.main.compose.rememberShellContentPadding
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.delay

@Composable
fun MangaDetailsComposeHost(
    state: MangaDetailsUiState,
    listState: LazyListState,
    shellState: MainShellState?,
    isTablet: Boolean,
    hingeGapPx: Int,
    backgroundArgb: Int?,
    fullCoverVisible: Boolean,
    onDismissFullCover: () -> Unit,
    onSaveCover: () -> Unit,
    onShareCover: () -> Unit,
    onReplaceCover: () -> Unit,
    onDeleteCustomCover: () -> Unit = {},
    onChapterClick: (ChapterUiState) -> Unit,
    onChapterDownloadClick: (ChapterUiState) -> Unit,
    onChapterDownloadMenuAction: ((ChapterUiState, ChapterDownloadMenuAction) -> Unit)?,
    onChapterLongClick: (ChapterUiState) -> Unit,
    onCoverClick: () -> Unit,
    onCoverMenuAction: ((CoverMenuAction) -> Unit)?,
    onTextMenuAction: ((String, TextMenuAction) -> Unit)?,
    onSourceClick: (() -> Unit)? = null,
    onFavoriteClick: () -> Unit,
    onFavoriteLongClick: () -> Unit,
    onTrackClick: () -> Unit,
    onShareClick: () -> Unit,
    onEditClick: () -> Unit,
    onEditNotesClick: () -> Unit,
    onWebViewClick: () -> Unit,
    onWebViewLongClick: (() -> Unit)? = null,
    onDiscussionsClick: () -> Unit = {},
    onStartReadingClick: () -> Unit,
    onChapterFilterClick: () -> Unit,
    onToggleDescription: () -> Unit,
    onDescriptionLinkClick: ((String) -> Unit)? = null,
    onExternalLinkClick: ((String) -> Unit)? = null,
    onRelatedMangaClick: ((RelatedMangaCardUiState) -> Unit)? = null,
    onTagClick: (String) -> Unit,
    onTagAction: ((String, TagMenuAction) -> Unit)?,
    onScheduleClick: (() -> Unit)? = null,
    scheduleDialogVisible: Boolean = false,
    schedulePatternText: String = "",
    scheduleNextUpdateText: String? = null,
    scheduleIsOnBreak: Boolean = false,
    scheduleFetchInterval: Int = 0,
    onDismissScheduleDialog: () -> Unit = {},
    onSelectFetchIntervalDays: (Int) -> Unit = {},
    onRefresh: () -> Unit,
    onScroll: (scrollOffsetPx: Float, collapsedProgress: Float, isColored: Boolean) -> Unit,
    swipeToEndAction: ChapterSwipeAction = ChapterSwipeAction.DEFAULT_TO_END,
    swipeToStartAction: ChapterSwipeAction = ChapterSwipeAction.DEFAULT_TO_START,
    onChapterSwipeAction: ((ChapterUiState, ChapterSwipeAction) -> Unit)? = null,
    bulkActions: List<BulkActionItem> = emptyList(),
    onBulkActionClick: (String) -> Unit = {},
    liveDownloadStates: ChapterDownloadStateHolder? = null,
    liveSelectionStates: ChapterSelectionStateHolder? = null,
) {
    val density = LocalDensity.current
    val twentyDpPx = with(density) { 20.dp.toPx() }
    val collapseRangePx = with(density) { 120.dp.toPx() }.coerceAtLeast(1f)
    val contentPadding = rememberShellContentPadding(shellState = shellState)
    val topPadding = contentPadding.calculateTopPadding()
    val bottomPadding = contentPadding.calculateBottomPadding()
    val effectiveSelectionMode = liveSelectionStates?.selectionMode ?: state.selectionMode
    val showBulkBar = effectiveSelectionMode && bulkActions.isNotEmpty()
    val listBottomPadding = if (showBulkBar) bottomPadding + 80.dp else bottomPadding
    val hingeGapDp = with(density) { hingeGapPx.toDp() }

    LaunchedEffect(listState) {
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
            val progress =
                if (index > 0) {
                    1f
                } else {
                    ((offset - twentyDpPx) / collapseRangePx).coerceIn(0f, 1f)
                }
            onScroll(offset.toFloat(), progress, index > 0 || offset > 0)
        }
    }

    val background = backgroundArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.background
    var lastNonEmptyBulkActions by remember { mutableStateOf(bulkActions) }
    if (bulkActions.isNotEmpty()) {
        lastNonEmptyBulkActions = bulkActions
    }
    val overlayOwner = remember { Any() }
    val showBulkBarState = rememberUpdatedState(showBulkBar)
    val bulkActionsState = rememberUpdatedState(lastNonEmptyBulkActions)
    val onBulkActionClickState = rememberUpdatedState(onBulkActionClick)
    val accentColorState = rememberUpdatedState(state.header.accentColor)
    val bottomPaddingState = rememberUpdatedState(bottomPadding)
    var overlayRegistered by remember(shellState) { mutableStateOf(false) }

    val overlayContent: @Composable (HazeState?) -> Unit =
        remember(overlayOwner) {
            { shellBlurState ->
                var entered by remember(overlayOwner) { mutableStateOf(false) }
                LaunchedEffect(overlayOwner) { entered = true }
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    BulkActionBar(
                        visible = entered && showBulkBarState.value,
                        actions = bulkActionsState.value,
                        onActionClick = onBulkActionClickState.value,
                        accentColor = accentColorState.value,
                        blurState = shellBlurState,
                        modifier = Modifier.padding(bottom = bottomPaddingState.value),
                    )
                }
            }
        }

    LaunchedEffect(shellState, showBulkBar) {
        val shell = shellState ?: return@LaunchedEffect
        if (showBulkBar) {
            overlayRegistered = true
            shell.setBulkActionBarOverlay(overlayOwner, overlayContent)
        } else if (overlayRegistered) {
            delay(350L)
            shell.clearBulkActionBarOverlay(overlayOwner)
            overlayRegistered = false
        }
    }

    DisposableEffect(shellState) {
        onDispose {
            shellState?.clearBulkActionBarOverlay(overlayOwner)
        }
    }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(background),
    ) {
        MangaDetailsScreen(
            state = state,
            modifier = Modifier.fillMaxSize(),
            topPadding = topPadding,
            bottomPadding = listBottomPadding,
            isTablet = isTablet,
            hingeGap = hingeGapDp,
            backgroundColor = background,
            onChapterClick = onChapterClick,
            onChapterDownloadClick = onChapterDownloadClick,
            onChapterDownloadMenuAction = onChapterDownloadMenuAction,
            onChapterLongClick = onChapterLongClick,
            onCoverClick = onCoverClick,
            onCoverMenuAction = onCoverMenuAction,
            onTextMenuAction = onTextMenuAction,
            onSourceClick = onSourceClick,
            onFavoriteClick = onFavoriteClick,
            onFavoriteLongClick = onFavoriteLongClick,
            onTrackClick = onTrackClick,
            onShareClick = onShareClick,
            onEditClick = onEditClick,
            onEditNotesClick = onEditNotesClick,
            onWebViewClick = onWebViewClick,
            onWebViewLongClick = onWebViewLongClick,
            onDiscussionsClick = onDiscussionsClick,
            onStartReadingClick = onStartReadingClick,
            onChapterFilterClick = onChapterFilterClick,
            onToggleDescription = onToggleDescription,
            onDescriptionLinkClick = onDescriptionLinkClick,
            onExternalLinkClick = onExternalLinkClick,
            onRelatedMangaClick = onRelatedMangaClick,
            onTagClick = onTagClick,
            onTagAction = onTagAction,
            onScheduleClick = onScheduleClick,
            onRefresh = onRefresh,
            listState = listState,
            swipeToEndAction = swipeToEndAction,
            swipeToStartAction = swipeToStartAction,
            onChapterSwipeAction = onChapterSwipeAction,
            liveDownloadStates = liveDownloadStates,
            liveSelectionStates = liveSelectionStates,
        )

        if (scheduleDialogVisible) {
            ReleaseScheduleDialog(
                patternText = schedulePatternText,
                nextUpdateText = scheduleNextUpdateText,
                isOnBreak = scheduleIsOnBreak,
                currentFetchInterval = scheduleFetchInterval,
                onSelectIntervalDays = onSelectFetchIntervalDays,
                onDismiss = onDismissScheduleDialog,
            )
        }

        if (shellState == null) {
            BulkActionBar(
                visible = showBulkBar,
                actions = lastNonEmptyBulkActions,
                onActionClick = onBulkActionClick,
                accentColor = state.header.accentColor,
                blurState = null,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = bottomPadding),
            )
        }

        if (fullCoverVisible) {
            FullCoverZoomDialog(
                coverModel = state.header.coverModel,
                canReplace = state.isFavorite && !state.isLocked,
                canDeleteCustomCover = state.isFavorite && !state.isLocked && state.hasCustomCover,
                onDismiss = onDismissFullCover,
                onSave = onSaveCover,
                onShare = onShareCover,
                onReplace = {
                    onDismissFullCover()
                    onReplaceCover()
                },
                onDeleteCustomCover = {
                    onDismissFullCover()
                    onDeleteCustomCover()
                },
            )
        }
    }
}

@Composable
private fun FullCoverZoomDialog(
    coverModel: Any?,
    canReplace: Boolean,
    canDeleteCustomCover: Boolean,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onReplace: () -> Unit,
    onDeleteCustomCover: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }

        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.92f))
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { onDismiss() },
                            onDoubleTap = {
                                if (scale > 1.05f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.5f
                                }
                            },
                        )
                    }.pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 5f)
                            scale = newScale
                            offset =
                                if (newScale > 1f) {
                                    offset + pan
                                } else {
                                    Offset.Zero
                                }
                        }
                    },
        ) {
            AsyncImage(
                model = coverModel,
                contentDescription = stringResource(R.string.cover_of_image),
                contentScale = ContentScale.Fit,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 72.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
            )

            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.weight(1f))
                FilledTonalIconButton(
                    onClick = onDismiss,
                    colors =
                        IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color.Black.copy(alpha = 0.5f),
                            contentColor = Color.White,
                        ),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.close),
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.65f),
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 24.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledTonalIconButton(
                        onClick = onSave,
                        colors =
                            IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = Color.Transparent,
                                contentColor = Color.White,
                            ),
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = stringResource(R.string.save))
                    }
                    FilledTonalIconButton(
                        onClick = onShare,
                        colors =
                            IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = Color.Transparent,
                                contentColor = Color.White,
                            ),
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.share))
                    }
                    if (canReplace) {
                        FilledTonalIconButton(
                            onClick = onReplace,
                            colors =
                                IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = Color.Transparent,
                                    contentColor = Color.White,
                                ),
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.edit))
                        }
                    }
                    if (canDeleteCustomCover) {
                        FilledTonalIconButton(
                            onClick = onDeleteCustomCover,
                            colors =
                                IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = Color.Transparent,
                                    contentColor = Color.White,
                                ),
                        ) {
                            Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.reset_cover))
                        }
                    }
                }
            }
        }
    }
}
