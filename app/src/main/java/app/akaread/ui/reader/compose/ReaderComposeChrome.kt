package app.akaread.ui.reader.compose

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.MusicOff
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.core.model.PageBookmark
import app.akaread.data.bookmark.BookmarkTag
import app.akaread.data.bookmark.PanelCropRect
import app.akaread.data.community.ChapterDiscussionLink
import app.akaread.presentation.community.DiscussionSheetContent
import app.akaread.presentation.community.DiscussionSheetState
import app.akaread.presentation.core.components.AkaDropdownMenu
import app.akaread.presentation.core.components.AkaDropdownMenuItem
import app.akaread.presentation.core.components.HostWindowBlurEffect
import app.akaread.presentation.core.components.SheetCardDivider
import app.akaread.presentation.core.components.SheetCardGroup
import app.akaread.presentation.reader.ReaderAutoScrollControls
import app.akaread.presentation.reader.ReaderBottomBar
import app.akaread.presentation.reader.ReaderBottomButtonId
import app.akaread.presentation.reader.ReaderBottomButtonUi
import app.akaread.presentation.reader.ReaderFilterCompactPreviewBar
import app.akaread.presentation.reader.ReaderSeekBar
import app.akaread.presentation.reader.ReaderSettingsSheetContent
import app.akaread.presentation.reader.ReaderSettingsState
import app.akaread.presentation.reader.ReaderSettingsTab
import app.akaread.presentation.reader.ReaderTopBar
import app.akaread.presentation.reader.ReaderVerticalSeekBar
import app.akaread.ui.base.MaterialMenuSheet
import app.akaread.ui.main.compose.rememberBlurBarsEnabled
import app.akaread.ui.reader.AutoScrollSpeed
import app.akaread.ui.reader.cast.CastFitMode
import app.akaread.ui.reader.cast.CastMode
import app.akaread.ui.reader.cast.CastOrientation
import app.akaread.ui.reader.cast.CastRemoteCommand
import app.akaread.ui.reader.cast.CastSessionState
import app.akaread.ui.reader.cast.ReaderCastSheetContent
import app.akaread.ui.reader.bookmark.ChapterThumbnailScrubberSheetContent
import app.akaread.ui.reader.bookmark.GoToPageDialog
import app.akaread.ui.reader.bookmark.PageBookmarkDraft
import app.akaread.ui.reader.bookmark.PageBookmarkNoteSheetContent
import app.akaread.ui.reader.bookmark.PageDogEarIndicator
import app.akaread.ui.reader.bookmark.ThumbnailScrubberPage
import app.akaread.ui.reader.posture.ReaderTabletopControlDeck
import app.akaread.ui.reader.settings.FlashColor
import app.akaread.ui.reader.settings.OrientationType
import app.akaread.ui.reader.settings.PageLayout
import app.akaread.ui.reader.settings.ReadingModeType
import app.akaread.ui.reader.viewer.NormalizedCropRect
import app.akaread.ui.reader.viewer.PanelMarqueeCropOverlay
import app.akaread.ui.reader.viewer.ReaderMicroStatusBar
import app.akaread.ui.reader.viewer.ReaderMicroStatusState
import app.akaread.ui.reader.viewer.ViewerNavigation

class ReaderComposeChromeState {
    var topBarVisible by mutableStateOf(false)
    var bottomBarVisible by mutableStateOf(false)
    var title by mutableStateOf("")
    var subtitle by mutableStateOf<String?>(null)
    var bottomButtons by mutableStateOf<List<ReaderBottomButtonUi>>(emptyList())
    var showShiftInTopBar by mutableStateOf(false)
    var shiftTopIconRes by mutableStateOf(R.drawable.ic_page_next_outline_24dp)
    var isChapterBookmarked by mutableStateOf(false)
    var canOpenChapterInBrowser by mutableStateOf(false)
    var showChapterDiscussions by mutableStateOf(false)
    var hasBackgroundMusic by mutableStateOf(false)
    var isBackgroundMusicMuted by mutableStateOf(false)
    var isAutoScrolling by mutableStateOf(false)
    var autoScrollSpeed by mutableStateOf(AutoScrollSpeed.DEFAULT_SPEED)
    var showAutoScrollControls by mutableStateOf(true)

    var seekProgress by mutableStateOf(0f)
    var seekTotalPages by mutableStateOf(1)
    var leftPageText by mutableStateOf<String?>(null)
    var rightPageText by mutableStateOf<String?>(null)
    var hasMultiplePages by mutableStateOf(true)
    var hasPreviousChapter by mutableStateOf(true)
    var hasNextChapter by mutableStateOf(true)
    var isRtl by mutableStateOf(false)
    var isContinuous by mutableStateOf(false)
    var isPreviousLoading by mutableStateOf(false)
    var isNextLoading by mutableStateOf(false)
    var isLoadingAdjacent by mutableStateOf(false)
    var useVerticalSeekbar by mutableStateOf(false)
    var verticalSeekbarDockLeft by mutableStateOf(false)
    var verticalSeekbarHeightPercent by mutableStateOf(65)

    var activeMenuButton by mutableStateOf<ReaderBottomButtonId?>(null)
    var selectedReadingModeFlag by mutableStateOf(0)
    var selectedOrientationFlag by mutableStateOf(0)
    var selectedPageLayoutValue by mutableStateOf(PageLayout.SINGLE_PAGE.value)

    var settingsVisible by mutableStateOf(false)
    var settingsState by mutableStateOf(ReaderSettingsState())
    var selectedSettingsTab by mutableStateOf(ReaderSettingsTab.General)
    var filterPreviewOn by mutableStateOf(false)

    var hasDualSpread by mutableStateOf(false)
    var bookFoldShadowEnabled by mutableStateOf(false)
    var bookFoldShadowIntensity by mutableStateOf(0.55f)
    var bookFoldSpreadGapPx by mutableStateOf(0)
    var bookFoldDrawGutterStrip by mutableStateOf(false)
    var bookFoldGutterColor by mutableStateOf(Color.Black)

    var microStatusState by mutableStateOf(ReaderMicroStatusState())
    var marqueeCropActive by mutableStateOf(false)
    var marqueeCropPreviewTiles by mutableStateOf<List<Bitmap>>(emptyList())
    var marqueeCropOriginalWidth by mutableIntStateOf(0)
    var marqueeCropOriginalHeight by mutableIntStateOf(0)
    var marqueeCropIsWebtoon by mutableStateOf(false)
    var marqueeCropInitialScrollFraction by mutableFloatStateOf(0f)
    var marqueeCropForBookmark by mutableStateOf(false)

    var pageActionSheetVisible by mutableStateOf(false)
    var pageActionSheetItems by mutableStateOf<List<MaterialMenuSheet.MenuSheetItem>>(emptyList())
    var discussionSheet by mutableStateOf(DiscussionSheetState())
    var castSheetVisible by mutableStateOf(false)
    var castState by mutableStateOf(CastSessionState())
    var castRequiresPrivacyWarning by mutableStateOf(false)

    var currentPageIndex by mutableIntStateOf(0)
    var showPageDogEar by mutableStateOf(true)
    var isCurrentPageBookmarked by mutableStateOf(false)
    var tabletopBottomPaneHeightPx by mutableIntStateOf(0)
    var tabletopDeckDimmed by mutableStateOf(false)
    var chaptersSheetExpanded by mutableStateOf(false)
    var currentPageBookmarkColor by mutableIntStateOf(0)
    var bookmarkNoteSheetVisible by mutableStateOf(false)
    var editingBookmark by mutableStateOf<PageBookmark?>(null)
    var pendingBookmarkPanelCrop by mutableStateOf<PanelCropRect?>(null)
    var defaultBookmarkTag by mutableStateOf(BookmarkTag.FAVORITE)
    var thumbnailScrubberVisible by mutableStateOf(false)
    var thumbnailScrubberPages by mutableStateOf<List<ThumbnailScrubberPage>>(emptyList())
    var thumbnailScrubberIsOffline by mutableStateOf(false)
    var thumbnailGridColumns by mutableIntStateOf(3)
    var goToPageDialogVisible by mutableStateOf(false)

    var lastSeekIndex: Int = -1

    val previewEffective: Boolean
        get() = settingsVisible && selectedSettingsTab == ReaderSettingsTab.Filter && filterPreviewOn
}

data class ReaderChromeHandlers(
    val onBack: () -> Unit = {},
    val onTitleClick: () -> Unit = {},
    val onBottomButton: (ReaderBottomButtonId) -> Unit = {},
    val onBottomButtonLongClick: (ReaderBottomButtonId) -> Unit = {},
    val onMenuDismiss: () -> Unit = {},
    val onSelectReadingModeFlag: (Int) -> Unit = {},
    val onSelectOrientationFlag: (Int) -> Unit = {},
    val onSelectPageLayoutValue: (Int) -> Unit = {},
    val onShiftDoublePageTop: () -> Unit = {},
    val onToggleBookmark: () -> Unit = {},
    val onToggleBackgroundMusicMute: () -> Unit = {},
    val onToggleAutoScroll: () -> Unit = {},
    val onAutoScrollSpeedChange: (Float) -> Unit = {},
    val onShowAutoScrollControlsChange: (Boolean) -> Unit = {},
    val onOpenInBrowser: () -> Unit = {},
    val onShareChapterUrl: () -> Unit = {},
    val onOpenChapterDiscussions: () -> Unit = {},
    val onSeekProgressChange: (Float) -> Unit = {},
    val onSeekProgressFinished: () -> Unit = {},
    val onPreviousChapter: () -> Unit = {},
    val onNextChapter: () -> Unit = {},
    val onSettingsDismiss: () -> Unit = {},
    val onSettingsTabSelected: (ReaderSettingsTab) -> Unit = {},
    val onPreviewToggle: () -> Unit = {},
    val onOpenGlobalSettings: () -> Unit = {},
    val onCustomBrightnessEnabledChange: (Boolean) -> Unit = {},
    val onBrightnessChange: (Float) -> Unit = {},
    val onColorFilterEnabledChange: (Boolean) -> Unit = {},
    val onColorFilterModeChange: (Int) -> Unit = {},
    val onRedChange: (Float) -> Unit = {},
    val onGreenChange: (Float) -> Unit = {},
    val onBlueChange: (Float) -> Unit = {},
    val onAlphaChange: (Float) -> Unit = {},
    val onGrayscaleChange: (Boolean) -> Unit = {},
    val onInvertedChange: (Boolean) -> Unit = {},
    val onShowPageNumberChange: (Boolean) -> Unit = {},
    val onFullscreenChange: (Boolean) -> Unit = {},
    val onKeepScreenOnChange: (Boolean) -> Unit = {},
    val onShowFullMenuOnTapChange: (Boolean) -> Unit = {},
    val onAlwaysShowChapterTransitionChange: (Boolean) -> Unit = {},
    val onFlashEnabledChange: (Boolean) -> Unit = {},
    val onFlashDurationChange: (Int) -> Unit = {},
    val onFlashIntervalChange: (Int) -> Unit = {},
    val onFlashColorChange: (FlashColor) -> Unit = {},
    val onBackgroundMusicEnabledChange: (Boolean) -> Unit = {},
    val onBackgroundMusicVolumeChange: (Int) -> Unit = {},
    val onCropBordersChange: (Boolean) -> Unit = {},
    val onCropBordersWebtoonChange: (Boolean) -> Unit = {},
    val onPageTransitionsChange: (Boolean) -> Unit = {},
    val onInvertDoublePagesChange: (Boolean) -> Unit = {},
    val onDualPageRotateToFitChange: (Boolean) -> Unit = {},
    val onDualPageRotateToFitInvertChange: (Boolean) -> Unit = {},
    val onWebtoonInvertDoublePagesChange: (Boolean) -> Unit = {},
    val onDualPageRotateToFitWebtoonChange: (Boolean) -> Unit = {},
    val onDualPageRotateToFitInvertWebtoonChange: (Boolean) -> Unit = {},
    val onNavigationModePagerChange: (Int) -> Unit = {},
    val onNavigationModeWebtoonChange: (Int) -> Unit = {},
    val onPagerNavInvertedChange: (ViewerNavigation.TappingInvertMode) -> Unit = {},
    val onWebtoonNavInvertedChange: (ViewerNavigation.TappingInvertMode) -> Unit = {},
    val onReadingModeChange: (Int) -> Unit = {},
    val onOrientationChange: (Int) -> Unit = {},
    val onBackgroundColorChange: (Int) -> Unit = {},
    val onImageScaleTypeChange: (Int) -> Unit = {},
    val onZoomStartChange: (Int) -> Unit = {},
    val onLandscapeZoomChange: (Boolean) -> Unit = {},
    val onNavigateToPanChange: (Boolean) -> Unit = {},
    val onPageLayoutChange: (Int) -> Unit = {},
    val onPagerCutoutChange: (Int) -> Unit = {},
    val onLandscapeCutoutChange: (Int) -> Unit = {},
    val onWebtoonSidePaddingChange: (Int) -> Unit = {},
    val onWebtoonDoubleTapZoomEnabledChange: (Boolean) -> Unit = {},
    val onWebtoonEnableZoomOutChange: (Boolean) -> Unit = {},
    val onWebtoonPageLayoutChange: (Int) -> Unit = {},
    val onAmbientEdgeBackgroundChange: (Boolean) -> Unit = {},
    val onMagnifyingLoupeEnabledChange: (Boolean) -> Unit = {},
    val onMagnifyingLoupeZoomChange: (Float) -> Unit = {},
    val onBookFoldShadowEnabledChange: (Boolean) -> Unit = {},
    val onBookFoldShadowIntensityChange: (Int) -> Unit = {},
    val onDoublePageSpreadGapDpChange: (Int) -> Unit = {},
    val onVirtualBlankPageAtStartChange: (Boolean) -> Unit = {},
    val onReaderMicroStatusBarChange: (Boolean) -> Unit = {},
    val onReaderMicroStatusBatteryThresholdChange: (Int) -> Unit = {},
    val onMarqueeCropConfirm: (NormalizedCropRect) -> Unit = {},
    val onMarqueeCropDismiss: () -> Unit = {},
    val onDogEarClick: () -> Unit = {},
    val onOpenPageBookmarkSheet: () -> Unit = {},
    val onSavePageBookmark: (PageBookmarkDraft) -> Unit = {},
    val onDeletePageBookmark: (Long) -> Unit = {},
    val onDismissPageBookmarkSheet: () -> Unit = {},
    val onStartPanelBookmarkCrop: () -> Unit = {},
    val onClearPanelBookmarkCrop: () -> Unit = {},
    val onOpenThumbnailScrubber: () -> Unit = {},
    val onDismissThumbnailScrubber: () -> Unit = {},
    val onThumbnailScrubPageSelected: (Int) -> Unit = {},
    val onOpenGoToPageDialog: () -> Unit = {},
    val onDismissGoToPageDialog: () -> Unit = {},
    val onGoToPageConfirmed: (Int) -> Unit = {},
    val onPageActionSelected: (Int) -> Unit = {},
    val onDismissPageActionSheet: () -> Unit = {},
    val onDiscussionLinkClick: (ChapterDiscussionLink) -> Unit = {},
    val onDismissDiscussionSheet: () -> Unit = {},
    val onTabletopPreviousPage: () -> Unit = {},
    val onTabletopNextPage: () -> Unit = {},
    val onTabletopTogglePageBookmark: () -> Unit = {},
    val onTabletopOpenChapters: () -> Unit = {},
    val onTabletopOpenSettings: () -> Unit = {},
    val onToggleTabletopDeckDim: () -> Unit = {},
    val onOpenCastSheet: () -> Unit = {},
    val onDismissCastSheet: () -> Unit = {},
    val onCastSelectExternalDisplay: (Int) -> Unit = {},
    val onCastStartWebReceiver: () -> Unit = {},
    val onCastCopyUrl: (String) -> Unit = {},
    val onCastStop: () -> Unit = {},
    val onCastRemoteCommand: (CastRemoteCommand) -> Unit = {},
    val onCastFitModeChange: (CastFitMode) -> Unit = {},
    val onCastOrientationChange: (CastOrientation) -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderComposeChromeRoot(
    state: ReaderComposeChromeState,
    handlers: ReaderChromeHandlers,
    modifier: Modifier = Modifier,
) {
    val previewEffective = state.previewEffective
    val density = LocalDensity.current
    var topChromeHeightPx by remember { mutableIntStateOf(0) }
    var bottomChromeHeightPx by remember { mutableIntStateOf(0) }
    val tabletopActive = state.tabletopBottomPaneHeightPx > 0
    Box(modifier = modifier.fillMaxSize()) {
        if (state.microStatusState.visible &&
            !tabletopActive &&
            !state.topBarVisible &&
            !state.bottomBarVisible &&
            !state.settingsVisible &&
            !state.marqueeCropActive
        ) {
            ReaderMicroStatusBar(
                state = state.microStatusState,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        PageDogEarIndicator(
            visible =
                state.showPageDogEar &&
                    state.isCurrentPageBookmarked &&
                    !state.topBarVisible &&
                    !state.settingsVisible &&
                    !state.marqueeCropActive,
            accentColorArgb = state.currentPageBookmarkColor,
            onClick = handlers.onDogEarClick,
            modifier =
                Modifier
                    .align(Alignment.TopEnd)
                    .windowInsetsPadding(
                        WindowInsets.systemBars
                            .union(WindowInsets.displayCutout)
                            .only(WindowInsetsSides.Top + WindowInsetsSides.End),
                    ),
        )

        AnimatedVisibility(
            visible = state.topBarVisible && !previewEffective,
            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .onSizeChanged { if (it.height > 0) topChromeHeightPx = it.height },
        ) {
            ReaderTopBar(
                title = state.title,
                subtitle = state.subtitle,
                onBack = handlers.onBack,
                onTitleClick = handlers.onTitleClick,
            ) {
                if (state.showShiftInTopBar) {
                    IconButton(onClick = handlers.onShiftDoublePageTop) {
                        Icon(
                            painter = painterResource(state.shiftTopIconRes),
                            contentDescription = stringResource(R.string.shift_double_pages),
                        )
                    }
                }
                if (state.hasBackgroundMusic) {
                    IconButton(onClick = handlers.onToggleBackgroundMusicMute) {
                        Icon(
                            imageVector =
                                if (state.isBackgroundMusicMuted) {
                                    Icons.Outlined.MusicOff
                                } else {
                                    Icons.Outlined.MusicNote
                                },
                            contentDescription =
                                stringResource(
                                    if (state.isBackgroundMusicMuted) {
                                        R.string.unmute_background_music
                                    } else {
                                        R.string.mute_background_music
                                    },
                                ),
                            tint =
                                if (!state.isBackgroundMusicMuted) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    LocalContentColor.current
                                },
                        )
                    }
                }
                IconButton(onClick = handlers.onOpenCastSheet) {
                    val isCasting = state.castState.mode != CastMode.IDLE
                    Icon(
                        imageVector = if (isCasting) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                        contentDescription = stringResource(R.string.couch_cast_action),
                        tint =
                            if (isCasting) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                LocalContentColor.current
                            },
                    )
                }
                IconButton(onClick = handlers.onToggleAutoScroll) {
                    Icon(
                        painter =
                            painterResource(
                                if (state.isAutoScrolling) {
                                    R.drawable.ic_pause_24dp
                                } else {
                                    R.drawable.ic_play_arrow_24dp
                                },
                            ),
                        contentDescription =
                            stringResource(
                                if (state.isAutoScrolling) {
                                    R.string.pause_auto_scroll
                                } else {
                                    R.string.start_auto_scroll
                                },
                            ),
                        tint =
                            if (state.isAutoScrolling) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                LocalContentColor.current
                            },
                    )
                }
                IconButton(onClick = handlers.onToggleBookmark) {
                    Icon(
                        painter =
                            painterResource(
                                if (state.isChapterBookmarked) {
                                    R.drawable.ic_bookmark_24dp
                                } else {
                                    R.drawable.ic_bookmark_border_24dp
                                },
                            ),
                        contentDescription =
                            stringResource(
                                if (state.isChapterBookmarked) {
                                    R.string.action_remove_bookmark
                                } else {
                                    R.string.action_bookmark
                                },
                            ),
                        tint =
                            if (state.isChapterBookmarked) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                LocalContentColor.current
                            },
                    )
                }
                run {
                    var overflowExpanded by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { overflowExpanded = true }) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = stringResource(R.string.more),
                            )
                        }
                        AkaDropdownMenu(
                            expanded = overflowExpanded,
                            onDismissRequest = { overflowExpanded = false },
                        ) {
                            AkaDropdownMenuItem(
                                text = stringResource(R.string.page_bookmark_menu_action),
                                onClick = {
                                    overflowExpanded = false
                                    handlers.onOpenPageBookmarkSheet()
                                },
                            )
                            AkaDropdownMenuItem(
                                text = stringResource(R.string.chapter_thumbnail_scrubber_title),
                                onClick = {
                                    overflowExpanded = false
                                    handlers.onOpenThumbnailScrubber()
                                },
                            )
                            AkaDropdownMenuItem(
                                text = stringResource(R.string.go_to_page),
                                onClick = {
                                    overflowExpanded = false
                                    handlers.onOpenGoToPageDialog()
                                },
                            )
                            if (state.canOpenChapterInBrowser) {
                                AkaDropdownMenuItem(
                                    text = stringResource(R.string.open_in_browser),
                                    onClick = {
                                        overflowExpanded = false
                                        handlers.onOpenInBrowser()
                                    },
                                )
                                AkaDropdownMenuItem(
                                    text = stringResource(R.string.share_chapter),
                                    onClick = {
                                        overflowExpanded = false
                                        handlers.onShareChapterUrl()
                                    },
                                )
                            }
                            if (state.showChapterDiscussions) {
                                AkaDropdownMenuItem(
                                    text = stringResource(R.string.chapter_discussions),
                                    onClick = {
                                        overflowExpanded = false
                                        handlers.onOpenChapterDiscussions()
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (tabletopActive && !previewEffective && !state.settingsVisible && !state.marqueeCropActive && !state.chaptersSheetExpanded) {
            ReaderTabletopControlDeck(
                deckHeight = with(density) { state.tabletopBottomPaneHeightPx.toDp() },
                title = state.title,
                subtitle = state.subtitle,
                seekProgress = state.seekProgress,
                seekTotalPages = state.seekTotalPages,
                leftPageText = state.leftPageText,
                rightPageText = state.rightPageText,
                hasMultiplePages = state.hasMultiplePages,
                hasPreviousChapter = state.hasPreviousChapter,
                hasNextChapter = state.hasNextChapter,
                isRtl = state.isRtl,
                isContinuous = state.isContinuous,
                isPreviousLoading = state.isPreviousLoading,
                isNextLoading = state.isNextLoading,
                isLoadingAdjacent = state.isLoadingAdjacent,
                isAutoScrolling = state.isAutoScrolling,
                isPageBookmarked = state.isCurrentPageBookmarked,
                dimmed = state.tabletopDeckDimmed,
                onPreviousPage = handlers.onTabletopPreviousPage,
                onNextPage = handlers.onTabletopNextPage,
                onSeekProgressChange = handlers.onSeekProgressChange,
                onSeekProgressFinished = handlers.onSeekProgressFinished,
                onPreviousChapter = handlers.onPreviousChapter,
                onNextChapter = handlers.onNextChapter,
                onToggleAutoScroll = handlers.onToggleAutoScroll,
                onTogglePageBookmark = handlers.onTabletopTogglePageBookmark,
                onOpenChapters = handlers.onTabletopOpenChapters,
                onOpenSettings = handlers.onTabletopOpenSettings,
                onToggleDim = handlers.onToggleTabletopDeckDim,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        AnimatedVisibility(
            visible = state.bottomBarVisible && !previewEffective && !tabletopActive,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .onSizeChanged { if (it.height > 0) bottomChromeHeightPx = it.height },
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.showAutoScrollControls) {
                    ReaderAutoScrollControls(
                        isPlaying = state.isAutoScrolling,
                        speed = state.autoScrollSpeed,
                        onPlayPauseClick = handlers.onToggleAutoScroll,
                        onSpeedChange = handlers.onAutoScrollSpeedChange,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .widthIn(max = 360.dp)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
                ReaderBottomBar(
                    buttons = state.bottomButtons,
                    onButtonClick = { handlers.onBottomButton(it.id) },
                    onButtonLongClick = { handlers.onBottomButtonLongClick(it.id) },
                    buttonMenu = { buttonId ->
                        ReaderBottomButtonDropdown(
                            buttonId = buttonId,
                            state = state,
                            handlers = handlers,
                        )
                    },
                    seekBar = {
                        if ((state.hasMultiplePages || state.isContinuous) && !state.useVerticalSeekbar) {
                            ReaderSeekBar(
                                progress = state.seekProgress,
                                onProgressChange = handlers.onSeekProgressChange,
                                onProgressChangeFinished = handlers.onSeekProgressFinished,
                                leftPageText = state.leftPageText,
                                rightPageText = state.rightPageText,
                                totalPages = state.seekTotalPages,
                                isContinuous = state.isContinuous,
                                onPreviousChapter = handlers.onPreviousChapter,
                                onNextChapter = handlers.onNextChapter,
                                isPreviousLoading = state.isPreviousLoading,
                                isNextLoading = state.isNextLoading,
                                hasPreviousChapter = state.hasPreviousChapter,
                                hasNextChapter = state.hasNextChapter,
                                isRtl = state.isRtl,
                                enabled = !state.isLoadingAdjacent,
                            )
                        }
                    },
                )
            }
        }

        val dockLeft = state.verticalSeekbarDockLeft
        val fallbackTopDp =
            with(density) {
                WindowInsets.systemBars
                    .union(WindowInsets.displayCutout)
                    .getTop(density)
                    .toDp()
            } + 68.dp
        val fallbackBottomDp =
            with(density) {
                WindowInsets.systemBars
                    .union(WindowInsets.displayCutout)
                    .getBottom(density)
                    .toDp()
            } + if (state.showAutoScrollControls) 144.dp else 72.dp
        val topClearanceDp =
            if (topChromeHeightPx > 0) {
                with(density) { topChromeHeightPx.toDp() } + 12.dp
            } else {
                fallbackTopDp
            }
        val targetBottomClearanceDp =
            if (bottomChromeHeightPx > 0) {
                with(density) { bottomChromeHeightPx.toDp() } + 12.dp
            } else {
                fallbackBottomDp
            }
        val animatedBottomClearanceDp by animateDpAsState(
            targetValue = targetBottomClearanceDp,
            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
            label = "verticalSeekbarBottomClearance",
        )
        AnimatedVisibility(
            visible =
                state.bottomBarVisible &&
                    !previewEffective &&
                    (state.hasMultiplePages || state.isContinuous) &&
                    state.useVerticalSeekbar,
            enter = slideInHorizontally(initialOffsetX = { if (dockLeft) -it else it }) + fadeIn(),
            exit = slideOutHorizontally(targetOffsetX = { if (dockLeft) -it else it }) + fadeOut(),
            modifier =
                Modifier
                    .align(if (dockLeft) Alignment.BottomStart else Alignment.BottomEnd)
                    .windowInsetsPadding(
                        WindowInsets.systemBars
                            .union(WindowInsets.displayCutout)
                            .only(if (dockLeft) WindowInsetsSides.Start else WindowInsetsSides.End),
                    ).padding(
                        top = topClearanceDp,
                        bottom = animatedBottomClearanceDp,
                        start = if (dockLeft) 12.dp else 0.dp,
                        end = if (dockLeft) 0.dp else 12.dp,
                    ),
        ) {
            BoxWithConstraints(contentAlignment = if (dockLeft) Alignment.BottomStart else Alignment.BottomEnd) {
                val targetHeight =
                    (maxHeight * (state.verticalSeekbarHeightPercent.coerceIn(30, 90) / 100f))
                        .coerceIn(minOf(220.dp, maxHeight), maxHeight)
                ReaderVerticalSeekBar(
                    progress = state.seekProgress,
                    onProgressChange = handlers.onSeekProgressChange,
                    onProgressChangeFinished = handlers.onSeekProgressFinished,
                    topPageText = if (state.isRtl) state.rightPageText else state.leftPageText,
                    bottomPageText = if (state.isRtl) state.leftPageText else state.rightPageText,
                    totalPages = state.seekTotalPages,
                    isContinuous = state.isContinuous,
                    dockLeft = dockLeft,
                    onPreviousChapter = handlers.onPreviousChapter,
                    onNextChapter = handlers.onNextChapter,
                    isPreviousLoading = state.isPreviousLoading,
                    isNextLoading = state.isNextLoading,
                    hasPreviousChapter = state.hasPreviousChapter,
                    hasNextChapter = state.hasNextChapter,
                    enabled = !state.isLoadingAdjacent,
                    modifier = Modifier.height(targetHeight),
                )
            }
        }

        if (state.settingsVisible) {
            HostWindowBlurEffect(enabled = !previewEffective)
            val blurEnabled = rememberBlurBarsEnabled()
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = handlers.onSettingsDismiss,
                sheetState = sheetState,
                containerColor =
                    if (blurEnabled && !previewEffective) {
                        MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.9f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                scrimColor =
                    if (previewEffective) {
                        Color.Transparent
                    } else {
                        MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f)
                    },
            ) {
                if (previewEffective) {
                    Box(modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp)) {
                        ReaderFilterCompactPreviewBar(
                            state = state.settingsState,
                            onExitCompactPreview = handlers.onPreviewToggle,
                            onCustomBrightnessEnabledChange = handlers.onCustomBrightnessEnabledChange,
                            onBrightnessChange = handlers.onBrightnessChange,
                            onColorFilterEnabledChange = handlers.onColorFilterEnabledChange,
                            onRedChange = handlers.onRedChange,
                            onGreenChange = handlers.onGreenChange,
                            onBlueChange = handlers.onBlueChange,
                            onAlphaChange = handlers.onAlphaChange,
                        )
                    }
                } else {
                    Box(modifier = Modifier.fillMaxWidth().heightIn(max = 640.dp)) {
                        ReaderSettingsSheetContent(
                            state = state.settingsState,
                            selectedTab = state.selectedSettingsTab,
                            onTabSelected = handlers.onSettingsTabSelected,
                            modifier = Modifier.fillMaxSize(),
                            pagedTabLabelRes =
                                if (state.settingsState.isWebtoon) {
                                    R.string.long_strip
                                } else {
                                    R.string.paged
                                },
                            isPreviewActive = state.filterPreviewOn,
                            onPreviewToggle = handlers.onPreviewToggle,
                            onOpenGlobalSettings = handlers.onOpenGlobalSettings,
                            onCustomBrightnessEnabledChange = handlers.onCustomBrightnessEnabledChange,
                            onBrightnessChange = handlers.onBrightnessChange,
                            onColorFilterEnabledChange = handlers.onColorFilterEnabledChange,
                            onColorFilterModeChange = handlers.onColorFilterModeChange,
                            onRedChange = handlers.onRedChange,
                            onGreenChange = handlers.onGreenChange,
                            onBlueChange = handlers.onBlueChange,
                            onAlphaChange = handlers.onAlphaChange,
                            onGrayscaleChange = handlers.onGrayscaleChange,
                            onInvertedChange = handlers.onInvertedChange,
                            onShowPageNumberChange = handlers.onShowPageNumberChange,
                            onFullscreenChange = handlers.onFullscreenChange,
                            onKeepScreenOnChange = handlers.onKeepScreenOnChange,
                            onShowFullMenuOnTapChange = handlers.onShowFullMenuOnTapChange,
                            onAlwaysShowChapterTransitionChange = handlers.onAlwaysShowChapterTransitionChange,
                            onAutoScrollSpeedChange = handlers.onAutoScrollSpeedChange,
                            onShowAutoScrollControlsChange = handlers.onShowAutoScrollControlsChange,
                            onFlashEnabledChange = handlers.onFlashEnabledChange,
                            onFlashDurationChange = handlers.onFlashDurationChange,
                            onFlashIntervalChange = handlers.onFlashIntervalChange,
                            onFlashColorChange = handlers.onFlashColorChange,
                            onBackgroundMusicEnabledChange = handlers.onBackgroundMusicEnabledChange,
                            onBackgroundMusicVolumeChange = handlers.onBackgroundMusicVolumeChange,
                            onCropBordersChange = handlers.onCropBordersChange,
                            onCropBordersWebtoonChange = handlers.onCropBordersWebtoonChange,
                            onPageTransitionsChange = handlers.onPageTransitionsChange,
                            onInvertDoublePagesChange = handlers.onInvertDoublePagesChange,
                            onDualPageRotateToFitChange = handlers.onDualPageRotateToFitChange,
                            onDualPageRotateToFitInvertChange = handlers.onDualPageRotateToFitInvertChange,
                            onWebtoonInvertDoublePagesChange = handlers.onWebtoonInvertDoublePagesChange,
                            onDualPageRotateToFitWebtoonChange = handlers.onDualPageRotateToFitWebtoonChange,
                            onDualPageRotateToFitInvertWebtoonChange = handlers.onDualPageRotateToFitInvertWebtoonChange,
                            onNavigationModePagerChange = handlers.onNavigationModePagerChange,
                            onNavigationModeWebtoonChange = handlers.onNavigationModeWebtoonChange,
                            onPagerNavInvertedChange = handlers.onPagerNavInvertedChange,
                            onWebtoonNavInvertedChange = handlers.onWebtoonNavInvertedChange,
                            onReadingModeChange = handlers.onReadingModeChange,
                            onOrientationChange = handlers.onOrientationChange,
                            onBackgroundColorChange = handlers.onBackgroundColorChange,
                            onImageScaleTypeChange = handlers.onImageScaleTypeChange,
                            onZoomStartChange = handlers.onZoomStartChange,
                            onLandscapeZoomChange = handlers.onLandscapeZoomChange,
                            onNavigateToPanChange = handlers.onNavigateToPanChange,
                            onPageLayoutChange = handlers.onPageLayoutChange,
                            onPagerCutoutChange = handlers.onPagerCutoutChange,
                            onLandscapeCutoutChange = handlers.onLandscapeCutoutChange,
                            onWebtoonSidePaddingChange = handlers.onWebtoonSidePaddingChange,
                            onWebtoonDoubleTapZoomEnabledChange = handlers.onWebtoonDoubleTapZoomEnabledChange,
                            onWebtoonEnableZoomOutChange = handlers.onWebtoonEnableZoomOutChange,
                            onWebtoonPageLayoutChange = handlers.onWebtoonPageLayoutChange,
                            onAmbientEdgeBackgroundChange = handlers.onAmbientEdgeBackgroundChange,
                            onMagnifyingLoupeEnabledChange = handlers.onMagnifyingLoupeEnabledChange,
                            onMagnifyingLoupeZoomChange = handlers.onMagnifyingLoupeZoomChange,
                            onBookFoldShadowEnabledChange = handlers.onBookFoldShadowEnabledChange,
                            onBookFoldShadowIntensityChange = handlers.onBookFoldShadowIntensityChange,
                            onDoublePageSpreadGapDpChange = handlers.onDoublePageSpreadGapDpChange,
                            onVirtualBlankPageAtStartChange = handlers.onVirtualBlankPageAtStartChange,
                            onReaderMicroStatusBarChange = handlers.onReaderMicroStatusBarChange,
                            onReaderMicroStatusBatteryThresholdChange = handlers.onReaderMicroStatusBatteryThresholdChange,
                        )
                    }
                }
            }
        }

        if (state.bookmarkNoteSheetVisible) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = handlers.onDismissPageBookmarkSheet,
                sheetState = sheetState,
            ) {
                PageBookmarkNoteSheetContent(
                    pageIndex = state.currentPageIndex,
                    existingBookmark = state.editingBookmark,
                    pendingPanelCrop = state.pendingBookmarkPanelCrop,
                    defaultTag = state.defaultBookmarkTag,
                    onSave = handlers.onSavePageBookmark,
                    onDelete = handlers.onDeletePageBookmark,
                    onSelectPanelCrop = handlers.onStartPanelBookmarkCrop,
                    onClearPanelCrop = handlers.onClearPanelBookmarkCrop,
                    onDismiss = handlers.onDismissPageBookmarkSheet,
                )
            }
        }

        if (state.thumbnailScrubberVisible) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = handlers.onDismissThumbnailScrubber,
                sheetState = sheetState,
            ) {
                ChapterThumbnailScrubberSheetContent(
                    pages = state.thumbnailScrubberPages,
                    currentPageIndex = state.currentPageIndex,
                    isOffline = state.thumbnailScrubberIsOffline,
                    gridColumns = state.thumbnailGridColumns,
                    onSeekToPage = handlers.onThumbnailScrubPageSelected,
                    onOpenGoToPage = {
                        handlers.onDismissThumbnailScrubber()
                        handlers.onOpenGoToPageDialog()
                    },
                    onDismiss = handlers.onDismissThumbnailScrubber,
                )
            }
        }

        if (state.goToPageDialogVisible) {
            GoToPageDialog(
                currentPageIndex = state.currentPageIndex,
                totalPages = state.seekTotalPages,
                onConfirmPageIndex = handlers.onGoToPageConfirmed,
                onDismiss = handlers.onDismissGoToPageDialog,
            )
        }

        if (state.pageActionSheetVisible && state.pageActionSheetItems.isNotEmpty()) {
            HostWindowBlurEffect(enabled = true)
            val blurEnabled = rememberBlurBarsEnabled()
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = handlers.onDismissPageActionSheet,
                sheetState = sheetState,
                containerColor =
                    if (blurEnabled) {
                        MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.9f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
            ) {
                ReaderPageActionSheetContent(
                    items = state.pageActionSheetItems,
                    onItemClick = handlers.onPageActionSelected,
                )
            }
        }

        if (state.discussionSheet.visible) {
            HostWindowBlurEffect(enabled = true)
            val blurEnabled = rememberBlurBarsEnabled()
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = handlers.onDismissDiscussionSheet,
                sheetState = sheetState,
                containerColor =
                    if (blurEnabled) {
                        MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.9f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
            ) {
                DiscussionSheetContent(
                    title = state.discussionSheet.title,
                    subtitle = state.discussionSheet.subtitle,
                    loading = state.discussionSheet.loading,
                    links = state.discussionSheet.links,
                    onLinkClick = handlers.onDiscussionLinkClick,
                    showDragHandle = false,
                )
            }
        }

        if (state.castSheetVisible) {
            val castSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = handlers.onDismissCastSheet,
                sheetState = castSheetState,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                ReaderCastSheetContent(
                    state = state.castState,
                    requiresPrivacyWarning = state.castRequiresPrivacyWarning,
                    onSelectExternalDisplay = handlers.onCastSelectExternalDisplay,
                    onStartWebReceiver = handlers.onCastStartWebReceiver,
                    onCopyUrl = handlers.onCastCopyUrl,
                    onStopCasting = handlers.onCastStop,
                    onRemoteCommand = handlers.onCastRemoteCommand,
                    onFitModeChange = handlers.onCastFitModeChange,
                    onOrientationChange = handlers.onCastOrientationChange,
                )
            }
        }

        if (state.marqueeCropActive) {
            PanelMarqueeCropOverlay(
                previewTiles = state.marqueeCropPreviewTiles,
                originalWidth = state.marqueeCropOriginalWidth,
                originalHeight = state.marqueeCropOriginalHeight,
                isWebtoon = state.marqueeCropIsWebtoon,
                initialScrollFraction = state.marqueeCropInitialScrollFraction,
                forBookmark = state.marqueeCropForBookmark,
                onConfirm = handlers.onMarqueeCropConfirm,
                onDismiss = handlers.onMarqueeCropDismiss,
            )
        }
    }
}

@Composable
private fun ReaderPageActionSheetContent(
    items: List<MaterialMenuSheet.MenuSheetItem>,
    onItemClick: (Int) -> Unit,
) {
    val maxListHeight = (LocalConfiguration.current.screenHeightDp * 0.6f).dp.coerceAtLeast(220.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 20.dp),
    ) {
        SheetCardGroup(modifier = Modifier.heightIn(max = maxListHeight)) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 6.dp),
            ) {
                items.forEachIndexed { index, item ->
                    if (index > 0) {
                        SheetCardDivider()
                    }
                    val label = item.text ?: if (item.textRes != 0) stringResource(item.textRes) else ""
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(role = Role.Button, onClick = { onItemClick(item.id) })
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        if (item.drawable != 0) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier =
                                    Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                            ) {
                                Icon(
                                    painter = painterResource(item.drawable),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderBottomButtonDropdown(
    buttonId: ReaderBottomButtonId,
    state: ReaderComposeChromeState,
    handlers: ReaderChromeHandlers,
) {
    if (state.activeMenuButton != buttonId) return
    AkaDropdownMenu(
        expanded = true,
        onDismissRequest = handlers.onMenuDismiss,
    ) {
        when (buttonId) {
            ReaderBottomButtonId.ReadingMode -> {
                ReadingModeType.entries.forEach { mode ->
                    AkaDropdownMenuItem(
                        text = stringResource(mode.stringRes),
                        selected = mode.flagValue == state.selectedReadingModeFlag,
                        onClick = {
                            handlers.onMenuDismiss()
                            handlers.onSelectReadingModeFlag(mode.flagValue)
                        },
                    )
                }
            }
            ReaderBottomButtonId.Rotation -> {
                OrientationType.entries.forEach { orientation ->
                    AkaDropdownMenuItem(
                        text = stringResource(orientation.stringRes),
                        selected = orientation.flagValue == state.selectedOrientationFlag,
                        onClick = {
                            handlers.onMenuDismiss()
                            handlers.onSelectOrientationFlag(orientation.flagValue)
                        },
                    )
                }
            }
            ReaderBottomButtonId.PageLayout -> {
                listOf(
                    PageLayout.SINGLE_PAGE,
                    PageLayout.DOUBLE_PAGES,
                    PageLayout.SPLIT_PAGES,
                ).forEach { layout ->
                    AkaDropdownMenuItem(
                        text = stringResource(layout.stringRes),
                        selected = layout.value == state.selectedPageLayoutValue,
                        onClick = {
                            handlers.onMenuDismiss()
                            handlers.onSelectPageLayoutValue(layout.value)
                        },
                    )
                }
            }
            else -> Unit
        }
    }
}
