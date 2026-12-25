package app.akaread.presentation.manga

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.akaread.R
import app.akaread.presentation.library.FastListScrollbar
import app.akaread.presentation.library.onSecondaryClick
import app.akaread.data.preference.ChapterSwipeAction
import app.akaread.presentation.core.components.ErrorScreen
import app.akaread.presentation.core.components.LoadingScreen
import app.akaread.presentation.core.components.MangaCover

private const val CONTENT_TYPE_MANGA_HEADER = "manga-header"
private const val CONTENT_TYPE_START_READING = "start-reading"
private const val CONTENT_TYPE_RELATED_MANGA = "related-manga"
private const val CONTENT_TYPE_CHAPTERS_HEADER = "chapters-header"
private const val CONTENT_TYPE_CHAPTERS_EMPTY = "chapters-empty"
private const val CONTENT_TYPE_CHAPTER_ITEM = "chapter-item"
private const val CONTENT_TYPE_CHAPTERS_LOADING = "chapters-loading"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MangaDetailsScreen(
    state: MangaDetailsUiState,
    modifier: Modifier = Modifier,
    topPadding: Dp = 0.dp,
    bottomPadding: Dp = 0.dp,
    isTablet: Boolean = false,
    hingeGap: Dp = 0.dp,
    backgroundColor: Color? = null,
    onChapterClick: (ChapterUiState) -> Unit = {},
    onChapterDownloadClick: (ChapterUiState) -> Unit = {},
    onChapterDownloadMenuAction: ((ChapterUiState, ChapterDownloadMenuAction) -> Unit)? = null,
    onChapterLongClick: (ChapterUiState) -> Unit = {},
    onCoverClick: () -> Unit = {},
    onCoverMenuAction: ((CoverMenuAction) -> Unit)? = null,
    onTextMenuAction: ((String, TextMenuAction) -> Unit)? = null,
    onSourceClick: (() -> Unit)? = null,
    onFavoriteClick: () -> Unit = {},
    onFavoriteLongClick: (() -> Unit)? = null,
    onTrackClick: () -> Unit = {},
    onShareClick: () -> Unit = {},
    onEditClick: () -> Unit = {},
    onEditNotesClick: () -> Unit = {},
    onWebViewClick: () -> Unit = {},
    onWebViewLongClick: (() -> Unit)? = null,
    onDiscussionsClick: () -> Unit = {},
    onStartReadingClick: () -> Unit = {},
    onChapterFilterClick: () -> Unit = {},
    onToggleDescription: (() -> Unit)? = null,
    onDescriptionLinkClick: ((String) -> Unit)? = null,
    onExternalLinkClick: ((String) -> Unit)? = null,
    onRelatedMangaClick: ((RelatedMangaCardUiState) -> Unit)? = null,
    onTagClick: ((String) -> Unit)? = null,
    onTagAction: ((String, TagMenuAction) -> Unit)? = null,
    onScheduleClick: (() -> Unit)? = null,
    onRefresh: (() -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
    swipeToEndAction: ChapterSwipeAction = ChapterSwipeAction.DEFAULT_TO_END,
    swipeToStartAction: ChapterSwipeAction = ChapterSwipeAction.DEFAULT_TO_START,
    onChapterSwipeAction: ((ChapterUiState, ChapterSwipeAction) -> Unit)? = null,
    liveDownloadStates: ChapterDownloadStateHolder? = null,
    liveSelectionStates: ChapterSelectionStateHolder? = null,
) {
    val screenBg = backgroundColor ?: MaterialTheme.colorScheme.background

    if (state.isLoading && state.chapters.isEmpty() && state.errorMessage == null && state.header.title.isBlank()) {
        LoadingScreen(modifier = modifier.background(screenBg))
        return
    }
    if (state.errorMessage != null && state.chapters.isEmpty()) {
        ErrorScreen(
            message = state.errorMessage,
            onRetry = onRefresh,
            modifier = modifier.background(screenBg),
        )
        return
    }

    val pullState = rememberPullToRefreshState()
    val isLoadingOrRefreshing = state.isLoading || state.isRefreshing
    val showPullRefresh = isLoadingOrRefreshing && state.chapters.isNotEmpty()
    val showChaptersLoadingFooter = isLoadingOrRefreshing && state.chapters.isEmpty()
    val density = LocalDensity.current
    val twentyDpPx = remember(density) { with(density) { 20.dp.toPx() } }
    val collapseRangePx = remember(density) { with(density) { 120.dp.toPx() }.coerceAtLeast(1f) }
    val scrollOffsetProvider: () -> Float =
        remember(listState, isTablet) {
            {
                if (isTablet) {
                    0f
                } else if (listState.firstVisibleItemIndex > 0) {
                    600f
                } else {
                    listState.firstVisibleItemScrollOffset.toFloat()
                }
            }
        }
    val collapsedProgressProvider: () -> Float =
        remember(listState, isTablet, twentyDpPx, collapseRangePx) {
            {
                if (isTablet) {
                    0f
                } else if (listState.firstVisibleItemIndex > 0) {
                    1f
                } else {
                    ((listState.firstVisibleItemScrollOffset - twentyDpPx) / collapseRangePx).coerceIn(0f, 1f)
                }
            }
        }

    Box(modifier = modifier.background(screenBg)) {
        MangaDetailsBackdrop(
            model = state.header.backdropModel,
            height = topPadding + 280.dp,
            scrollOffsetProvider = scrollOffsetProvider,
            backgroundColor = screenBg,
            bannerModel = state.header.bannerModel,
            accentColor = state.header.accentColor,
        )

        val content: @Composable () -> Unit = {
            if (isTablet) {
                Row(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier =
                            Modifier
                                .weight(0.45f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState())
                                .padding(bottom = bottomPadding + 16.dp),
                    ) {
                        MangaDetailsHeader(
                            state = state.header,
                            scrollOffsetPx = 0f,
                            collapsedProgress = 0f,
                            descriptionExpanded = state.descriptionExpanded,
                            topPadding = topPadding + 12.dp,
                            showBackdrop = false,
                            backgroundColor = screenBg,
                            coverMenuConfig = state.coverMenuConfig,
                            textMenuConfig = state.textMenuConfig,
                            tagMenuConfig = state.tagMenuConfig,
                            onCoverClick = onCoverClick,
                            onCoverMenuAction = onCoverMenuAction,
                            onTextMenuAction = onTextMenuAction,
                            onSourceClick = onSourceClick,
                            onToggleDescription = onToggleDescription,
                            onDescriptionLinkClick = onDescriptionLinkClick,
                            onExternalLinkClick = onExternalLinkClick,
                            onEditNotesClick = if (state.showNotesButton) onEditNotesClick else null,
                            onTagClick = onTagClick,
                            onTagAction = onTagAction,
                            onScheduleClick = onScheduleClick,
                            actionsContent = {
                                MangaDetailsActionGroup(
                                    state = state,
                                    onFavoriteClick = onFavoriteClick,
                                    onFavoriteLongClick = onFavoriteLongClick,
                                    onTrackClick = onTrackClick,
                                    onShareClick = onShareClick,
                                    onEditClick = onEditClick,
                                    onEditNotesClick = onEditNotesClick,
                                    onWebViewClick = onWebViewClick,
                                    onWebViewLongClick = onWebViewLongClick,
                                    onDiscussionsClick = onDiscussionsClick,
                                )
                            },
                        )
                        if (state.startReadingText != null) {
                            StartReadingButton(
                                text = state.startReadingText,
                                accentColor = state.header.accentColor,
                                onClick = onStartReadingClick,
                                modifier = Modifier.padding(top = 12.dp),
                            )
                        }
                        if (state.relatedState !is RelatedMangaSectionState.Hidden) {
                            RelatedMangaSection(
                                state = state.relatedState,
                                accentColor = state.header.accentColor,
                                onRelatedMangaClick = onRelatedMangaClick,
                            )
                        }
                    }
                    if (hingeGap > 0.dp) {
                        Spacer(modifier = Modifier.width(hingeGap))
                    }
                    ChaptersLazyList(
                        state = state,
                        listState = listState,
                        showChaptersLoadingFooter = showChaptersLoadingFooter,
                        contentPadding = PaddingValues(top = topPadding + 4.dp, bottom = bottomPadding + 16.dp),
                        modifier = Modifier.weight(0.55f).fillMaxHeight(),
                        onChapterClick = onChapterClick,
                        onChapterDownloadClick = onChapterDownloadClick,
                        onChapterDownloadMenuAction = onChapterDownloadMenuAction,
                        onChapterLongClick = onChapterLongClick,
                        onChapterFilterClick = onChapterFilterClick,
                        swipeToEndAction = swipeToEndAction,
                        swipeToStartAction = swipeToStartAction,
                        onChapterSwipeAction = onChapterSwipeAction,
                        liveDownloadStates = liveDownloadStates,
                        liveSelectionStates = liveSelectionStates,
                    )
                }
            } else {
                MangaDetailsPhoneList(
                    state = state,
                    listState = listState,
                    showChaptersLoadingFooter = showChaptersLoadingFooter,
                    topPadding = topPadding,
                    bottomPadding = bottomPadding + 16.dp,
                    screenBg = screenBg,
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
                    scrollOffsetProvider = scrollOffsetProvider,
                    collapsedProgressProvider = collapsedProgressProvider,
                    swipeToEndAction = swipeToEndAction,
                    swipeToStartAction = swipeToStartAction,
                    onChapterSwipeAction = onChapterSwipeAction,
                    liveDownloadStates = liveDownloadStates,
                    liveSelectionStates = liveSelectionStates,
                )
            }
        }

        if (onRefresh != null) {
            PullToRefreshBox(
                isRefreshing = showPullRefresh,
                onRefresh = onRefresh,
                state = pullState,
                modifier = Modifier.fillMaxSize(),
                indicator = {
                    PullToRefreshDefaults.LoadingIndicator(
                        state = pullState,
                        isRefreshing = showPullRefresh,
                        modifier =
                            Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = topPadding),
                    )
                },
            ) {
                content()
            }
        } else {
            content()
        }

        if (state.chapters.size > 10) {
            val showRelated = state.relatedState !is RelatedMangaSectionState.Hidden
            val headerItemOffset =
                if (isTablet) {
                    1
                } else {
                    2 + (if (state.startReadingText != null) 1 else 0) + (if (showRelated) 1 else 0)
                }
            FastListScrollbar(
                listState = listState,
                topPadding = topPadding,
                bottomPadding = bottomPadding + 16.dp,
                labelForIndex = { idx ->
                    val chapterIdx = (idx - headerItemOffset).coerceIn(0, state.chapters.lastIndex)
                    val ch = state.chapters.getOrNull(chapterIdx) ?: return@FastListScrollbar ""
                    ch.title.take(18)
                },
            )
        }
    }
}

@Composable
private fun MangaDetailsPhoneList(
    state: MangaDetailsUiState,
    listState: LazyListState,
    showChaptersLoadingFooter: Boolean,
    topPadding: Dp,
    bottomPadding: Dp,
    screenBg: Color,
    onChapterClick: (ChapterUiState) -> Unit,
    onChapterDownloadClick: (ChapterUiState) -> Unit,
    onChapterDownloadMenuAction: ((ChapterUiState, ChapterDownloadMenuAction) -> Unit)?,
    onChapterLongClick: (ChapterUiState) -> Unit,
    onCoverClick: () -> Unit,
    onCoverMenuAction: ((CoverMenuAction) -> Unit)?,
    onTextMenuAction: ((String, TextMenuAction) -> Unit)?,
    onSourceClick: (() -> Unit)?,
    onFavoriteClick: () -> Unit,
    onFavoriteLongClick: (() -> Unit)?,
    onTrackClick: () -> Unit,
    onShareClick: () -> Unit,
    onEditClick: () -> Unit,
    onEditNotesClick: () -> Unit,
    onWebViewClick: () -> Unit,
    onWebViewLongClick: (() -> Unit)?,
    onDiscussionsClick: () -> Unit,
    onStartReadingClick: () -> Unit,
    onChapterFilterClick: () -> Unit,
    onToggleDescription: (() -> Unit)?,
    onDescriptionLinkClick: ((String) -> Unit)?,
    onExternalLinkClick: ((String) -> Unit)?,
    onRelatedMangaClick: ((RelatedMangaCardUiState) -> Unit)?,
    onTagClick: ((String) -> Unit)?,
    onTagAction: ((String, TagMenuAction) -> Unit)?,
    onScheduleClick: (() -> Unit)?,
    scrollOffsetProvider: () -> Float,
    collapsedProgressProvider: () -> Float,
    swipeToEndAction: ChapterSwipeAction,
    swipeToStartAction: ChapterSwipeAction,
    onChapterSwipeAction: ((ChapterUiState, ChapterSwipeAction) -> Unit)?,
    liveDownloadStates: ChapterDownloadStateHolder?,
    liveSelectionStates: ChapterSelectionStateHolder?,
) {
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(bottom = bottomPadding),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "manga-header", contentType = CONTENT_TYPE_MANGA_HEADER) {
            MangaDetailsHeader(
                state = state.header,
                scrollOffsetProvider = scrollOffsetProvider,
                collapsedProgressProvider = collapsedProgressProvider,
                descriptionExpanded = state.descriptionExpanded,
                topPadding = topPadding + 8.dp,
                showBackdrop = false,
                backgroundColor = screenBg,
                coverMenuConfig = state.coverMenuConfig,
                textMenuConfig = state.textMenuConfig,
                tagMenuConfig = state.tagMenuConfig,
                onCoverClick = onCoverClick,
                onCoverMenuAction = onCoverMenuAction,
                onTextMenuAction = onTextMenuAction,
                onSourceClick = onSourceClick,
                onToggleDescription = onToggleDescription,
                onDescriptionLinkClick = onDescriptionLinkClick,
                onExternalLinkClick = onExternalLinkClick,
                onEditNotesClick = if (state.showNotesButton) onEditNotesClick else null,
                onTagClick = onTagClick,
                onTagAction = onTagAction,
                onScheduleClick = onScheduleClick,
                actionsContent = {
                    MangaDetailsActionGroup(
                        state = state,
                        onFavoriteClick = onFavoriteClick,
                        onFavoriteLongClick = onFavoriteLongClick,
                        onTrackClick = onTrackClick,
                        onShareClick = onShareClick,
                        onEditClick = onEditClick,
                        onEditNotesClick = onEditNotesClick,
                        onWebViewClick = onWebViewClick,
                        onWebViewLongClick = onWebViewLongClick,
                        onDiscussionsClick = onDiscussionsClick,
                    )
                },
            )
        }
        if (state.startReadingText != null) {
            item(key = "start-reading", contentType = CONTENT_TYPE_START_READING) {
                StartReadingButton(
                    text = state.startReadingText,
                    accentColor = state.header.accentColor,
                    onClick = onStartReadingClick,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                )
            }
        }
        if (state.relatedState !is RelatedMangaSectionState.Hidden) {
            item(key = "related-manga", contentType = CONTENT_TYPE_RELATED_MANGA) {
                RelatedMangaSection(
                    state = state.relatedState,
                    accentColor = state.header.accentColor,
                    onRelatedMangaClick = onRelatedMangaClick,
                )
            }
        }
        item(key = "chapters-header", contentType = CONTENT_TYPE_CHAPTERS_HEADER) {
            ChaptersSectionHeader(
                state = state,
                onChapterFilterClick = onChapterFilterClick,
            )
        }
        if (state.chapters.isEmpty() && !showChaptersLoadingFooter && state.emptyMessage != null) {
            item(key = "chapters-empty", contentType = CONTENT_TYPE_CHAPTERS_EMPTY) {
                EmptyChaptersMessage(message = state.emptyMessage)
            }
        }
        itemsIndexed(
            items = state.chapters,
            key = { _, it -> it.id },
            contentType = { _, _ -> CONTENT_TYPE_CHAPTER_ITEM },
        ) { index, chapter ->
            val isFirstInGroup = index == 0 || (chapter.missingGap && chapter.missingGapText != null)
            val nextChapter = state.chapters.getOrNull(index + 1)
            val isLastInGroup = nextChapter == null || (nextChapter.missingGap && nextChapter.missingGapText != null)
            val inSelectionMode = liveSelectionStates?.selectionMode ?: state.selectionMode
            ChapterListItem(
                chapter = chapter,
                modifier = Modifier.onSecondaryClick(chapter.id) { onChapterLongClick(chapter) },
                isFirstInGroup = isFirstInGroup,
                isLastInGroup = isLastInGroup,
                onClick = { onChapterClick(chapter) },
                onDownloadClick = { onChapterDownloadClick(chapter) },
                onDownloadMenuAction =
                    onChapterDownloadMenuAction?.let { handler ->
                        { action -> handler(chapter, action) }
                    },
                onLongClick = { onChapterLongClick(chapter) },
                accentColor = state.header.accentColor,
                swipeToEndAction = swipeToEndAction,
                swipeToStartAction = swipeToStartAction,
                onSwipeAction =
                    if (inSelectionMode) {
                        null
                    } else {
                        onChapterSwipeAction?.let { handler -> { action -> handler(chapter, action) } }
                    },
                liveDownloadStates = liveDownloadStates,
                liveSelectionStates = liveSelectionStates,
            )
        }
        if (showChaptersLoadingFooter) {
            item(key = "chapters-loading", contentType = CONTENT_TYPE_CHAPTERS_LOADING) {
                ChaptersLoadingFooter()
            }
        }
    }
}

@Composable
private fun ChaptersLazyList(
    state: MangaDetailsUiState,
    listState: LazyListState,
    showChaptersLoadingFooter: Boolean,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    onChapterClick: (ChapterUiState) -> Unit,
    onChapterDownloadClick: (ChapterUiState) -> Unit,
    onChapterDownloadMenuAction: ((ChapterUiState, ChapterDownloadMenuAction) -> Unit)?,
    onChapterLongClick: (ChapterUiState) -> Unit,
    onChapterFilterClick: () -> Unit,
    swipeToEndAction: ChapterSwipeAction,
    swipeToStartAction: ChapterSwipeAction,
    onChapterSwipeAction: ((ChapterUiState, ChapterSwipeAction) -> Unit)?,
    liveDownloadStates: ChapterDownloadStateHolder?,
    liveSelectionStates: ChapterSelectionStateHolder?,
) {
    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        modifier = modifier,
    ) {
        item(key = "chapters-header", contentType = CONTENT_TYPE_CHAPTERS_HEADER) {
            ChaptersSectionHeader(
                state = state,
                onChapterFilterClick = onChapterFilterClick,
            )
        }
        if (state.chapters.isEmpty() && !showChaptersLoadingFooter && state.emptyMessage != null) {
            item(key = "chapters-empty", contentType = CONTENT_TYPE_CHAPTERS_EMPTY) {
                EmptyChaptersMessage(message = state.emptyMessage)
            }
        }
        itemsIndexed(
            items = state.chapters,
            key = { _, it -> it.id },
            contentType = { _, _ -> CONTENT_TYPE_CHAPTER_ITEM },
        ) { index, chapter ->
            val isFirstInGroup = index == 0 || (chapter.missingGap && chapter.missingGapText != null)
            val nextChapter = state.chapters.getOrNull(index + 1)
            val isLastInGroup = nextChapter == null || (nextChapter.missingGap && nextChapter.missingGapText != null)
            val inSelectionMode = liveSelectionStates?.selectionMode ?: state.selectionMode
            ChapterListItem(
                chapter = chapter,
                modifier = Modifier.onSecondaryClick(chapter.id) { onChapterLongClick(chapter) },
                isFirstInGroup = isFirstInGroup,
                isLastInGroup = isLastInGroup,
                onClick = { onChapterClick(chapter) },
                onDownloadClick = { onChapterDownloadClick(chapter) },
                onDownloadMenuAction =
                    onChapterDownloadMenuAction?.let { handler ->
                        { action -> handler(chapter, action) }
                    },
                onLongClick = { onChapterLongClick(chapter) },
                accentColor = state.header.accentColor,
                swipeToEndAction = swipeToEndAction,
                swipeToStartAction = swipeToStartAction,
                onSwipeAction =
                    if (inSelectionMode) {
                        null
                    } else {
                        onChapterSwipeAction?.let { handler -> { action -> handler(chapter, action) } }
                    },
                liveDownloadStates = liveDownloadStates,
                liveSelectionStates = liveSelectionStates,
            )
        }
        if (showChaptersLoadingFooter) {
            item(key = "chapters-loading", contentType = CONTENT_TYPE_CHAPTERS_LOADING) {
                ChaptersLoadingFooter()
            }
        }
    }
}

private val RelatedCoverShape = RoundedCornerShape(12.dp)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RelatedMangaSection(
    state: RelatedMangaSectionState,
    accentColor: Color?,
    onRelatedMangaClick: ((RelatedMangaCardUiState) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    if (state is RelatedMangaSectionState.Hidden) return
    val accent = accentColor ?: MaterialTheme.colorScheme.primary
    val titleColor = MaterialTheme.colorScheme.onSurface.hueShiftedToAccent(accentColor)

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 4.dp),
    ) {
        Text(
            text = stringResource(R.string.related_manga),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = titleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
        when (state) {
            RelatedMangaSectionState.Hidden -> Unit
            RelatedMangaSectionState.Loading -> {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    LoadingIndicator(modifier = Modifier.size(28.dp))
                }
            }
            is RelatedMangaSectionState.Loaded -> {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(items = state.items, key = { index, card -> "${card.url}_$index" }) { _, card ->
                        RelatedMangaCard(
                            card = card,
                            titleColor = titleColor,
                            badgeContainerColor = accent,
                            onClick = onRelatedMangaClick?.let { handler -> { handler(card) } },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RelatedMangaCard(
    card: RelatedMangaCardUiState,
    titleColor: Color,
    badgeContainerColor: Color,
    onClick: (() -> Unit)?,
) {
    Column(
        modifier =
            Modifier
                .width(104.dp)
                .clip(RelatedCoverShape)
                .then(
                    if (onClick != null) {
                        Modifier.clickable(onClick = onClick)
                    } else {
                        Modifier
                    },
                ),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.67f),
        ) {
            Surface(
                shape = RelatedCoverShape,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxSize(),
            ) {
                MangaCover(
                    model = card.mangaModel ?: card.thumbnailUrl,
                    contentDescription = card.title,
                    modifier = Modifier.clip(RelatedCoverShape),
                )
            }
            if (card.inLibrary) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = badgeContainerColor,
                    contentColor = badgeContainerColor.contentColorForBackground(),
                    modifier =
                        Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.in_library),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
        Text(
            text = card.title,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = titleColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun StartReadingButton(
    text: String,
    accentColor: Color?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = accentColor ?: MaterialTheme.colorScheme.primary
    val content = container.contentColorForBackground()
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        colors =
            ButtonDefaults.buttonColors(
                containerColor = container,
                contentColor = content,
            ),
        contentPadding = PaddingValues(horizontal = 20.dp),
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(48.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.PlayArrow,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ChaptersSectionHeader(
    state: MangaDetailsUiState,
    onChapterFilterClick: () -> Unit,
) {
    val accent = state.header.accentColor ?: MaterialTheme.colorScheme.primary
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onChapterFilterClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = state.chaptersTitleText ?: stringResource(R.string.chapters),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface.hueShiftedToAccent(state.header.accentColor),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!state.filtersText.isNullOrBlank()) {
            Text(
                text = state.filtersText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.hueShiftedToAccent(state.header.accentColor),
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }
        Icon(
            imageVector = Icons.Filled.FilterList,
            contentDescription = stringResource(R.string.sort_and_filter),
            tint = accent,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun EmptyChaptersMessage(message: String) {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ChaptersLoadingFooter() {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        LoadingIndicator()
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun MangaDetailsActionGroup(
    state: MangaDetailsUiState,
    onFavoriteClick: () -> Unit,
    onFavoriteLongClick: (() -> Unit)?,
    onTrackClick: () -> Unit,
    onShareClick: () -> Unit,
    onEditClick: () -> Unit,
    onEditNotesClick: () -> Unit,
    onWebViewClick: () -> Unit,
    onWebViewLongClick: (() -> Unit)? = null,
    onDiscussionsClick: () -> Unit = {},
) {
    val accent = state.header.accentColor ?: MaterialTheme.colorScheme.primary
    val onAccent = accent.contentColorForBackground()
    val tonalContentColor =
        if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
            if (accent.luminance() > 0.65f) MaterialTheme.colorScheme.onSurface else accent
        } else {
            if (accent.luminance() < 0.2f) MaterialTheme.colorScheme.onSurface else accent
        }
    val haptic = LocalHapticFeedback.current
    val pillShape = RoundedCornerShape(20.dp)

    FlowRow(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        val favoriteFilled = state.isFavorite && !state.isLocked
        Surface(
            shape = pillShape,
            color = if (favoriteFilled) accent else Color.Transparent,
            contentColor =
                when {
                    favoriteFilled -> onAccent
                    state.isLocked -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> tonalContentColor
                },
            border =
                when {
                    favoriteFilled -> null
                    state.isLocked -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    else -> BorderStroke(1.dp, accent.copy(alpha = 0.65f))
                },
            modifier =
                Modifier
                    .height(40.dp)
                    .clip(pillShape)
                    .combinedClickable(
                        role = Role.Button,
                        onClick = onFavoriteClick,
                        onLongClick =
                            if (onFavoriteLongClick != null) {
                                {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onFavoriteLongClick()
                                }
                            } else {
                                null
                            },
                    ),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector =
                        when {
                            state.isLocked -> Icons.Filled.Lock
                            state.isFavorite -> Icons.Filled.Favorite
                            else -> Icons.Filled.FavoriteBorder
                        },
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text =
                        stringResource(
                            when {
                                state.isLocked -> R.string.unlock
                                state.isFavorite -> R.string.in_library
                                else -> R.string.add_to_library
                            },
                        ),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
            }
        }

        if (state.showTrackButton) {
            Surface(
                shape = pillShape,
                color = if (state.isTracked) accent.copy(alpha = 0.16f) else Color.Transparent,
                contentColor = if (state.isTracked) tonalContentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                border =
                    if (state.isTracked) {
                        null
                    } else {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    },
                modifier =
                    Modifier
                        .height(40.dp)
                        .clip(pillShape)
                        .clickable(role = Role.Button, onClick = onTrackClick),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = if (state.isTracked) Icons.Filled.Check else Icons.Filled.Sync,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(if (state.isTracked) R.string.tracked else R.string.tracking),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                        maxLines = 1,
                    )
                }
            }
        }

        val secondaryActions =
            buildList {
                if (state.showWebViewButton) {
                    add(
                        ActionButtonItem(
                            Icons.Filled.OpenInNew,
                            R.string.open_in_webview,
                            onWebViewClick,
                            onWebViewLongClick,
                        ),
                    )
                }
                if (state.showDiscussionsButton) {
                    add(ActionButtonItem(Icons.Outlined.Forum, R.string.series_discussions, onDiscussionsClick))
                }
                if (state.showShareButton) {
                    add(ActionButtonItem(Icons.Filled.Share, R.string.share, onShareClick))
                }
                if (state.showNotesButton) {
                    add(ActionButtonItem(Icons.Outlined.EditNote, R.string.action_edit_notes, onEditNotesClick))
                }
                if (state.showEditButton) {
                    add(ActionButtonItem(Icons.Filled.Edit, R.string.edit, onEditClick))
                }
            }
        if (secondaryActions.isNotEmpty()) {
            ConnectedIconButtonGroup(actions = secondaryActions)
        }
    }
}

private data class ActionButtonItem(
    val icon: ImageVector,
    val labelRes: Int,
    val onClick: () -> Unit,
    val onLongClick: (() -> Unit)? = null,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConnectedIconButtonGroup(actions: List<ActionButtonItem>) {
    val haptic = LocalHapticFeedback.current
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        actions.forEachIndexed { index, action ->
            val shape: Shape =
                when {
                    actions.size == 1 -> CircleShape
                    index == 0 ->
                        RoundedCornerShape(
                            topStart = 20.dp,
                            bottomStart = 20.dp,
                            topEnd = 6.dp,
                            bottomEnd = 6.dp,
                        )
                    index == actions.lastIndex ->
                        RoundedCornerShape(
                            topStart = 6.dp,
                            bottomStart = 6.dp,
                            topEnd = 20.dp,
                            bottomEnd = 20.dp,
                        )
                    else -> RoundedCornerShape(6.dp)
                }
            Surface(
                shape = shape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier =
                    Modifier
                        .size(width = 42.dp, height = 40.dp)
                        .clip(shape)
                        .combinedClickable(
                            role = Role.Button,
                            onClick = action.onClick,
                            onLongClick =
                                action.onLongClick?.let { handler ->
                                    {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        handler()
                                    }
                                },
                        ),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = action.icon,
                        contentDescription = stringResource(action.labelRes),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
