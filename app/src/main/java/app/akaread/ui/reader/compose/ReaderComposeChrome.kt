package app.akaread.ui.reader.compose

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.MusicOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.presentation.core.components.HostWindowBlurEffect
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
import app.akaread.ui.main.compose.rememberBlurBarsEnabled
import app.akaread.ui.reader.AutoScrollSpeed
import app.akaread.ui.reader.settings.FlashColor
import app.akaread.ui.reader.settings.OrientationType
import app.akaread.ui.reader.settings.PageLayout
import app.akaread.ui.reader.settings.ReadingModeType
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
    var isPreviousLoading by mutableStateOf(false)
    var isNextLoading by mutableStateOf(false)
    var isLoadingAdjacent by mutableStateOf(false)

    var activeMenuButton by mutableStateOf<ReaderBottomButtonId?>(null)
    var selectedReadingModeFlag by mutableStateOf(0)
    var selectedOrientationFlag by mutableStateOf(0)
    var selectedPageLayoutValue by mutableStateOf(PageLayout.SINGLE_PAGE.value)

    var settingsVisible by mutableStateOf(false)
    var settingsState by mutableStateOf(ReaderSettingsState())
    var selectedSettingsTab by mutableStateOf(ReaderSettingsTab.General)
    var filterPreviewOn by mutableStateOf(false)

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
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderComposeChromeRoot(
    state: ReaderComposeChromeState,
    handlers: ReaderChromeHandlers,
    modifier: Modifier = Modifier,
) {
    val previewEffective = state.previewEffective
    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = state.topBarVisible && !previewEffective,
            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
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
                if (state.canOpenChapterInBrowser) {
                    var overflowExpanded by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { overflowExpanded = true }) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = stringResource(R.string.more),
                            )
                        }
                        DropdownMenu(
                            expanded = overflowExpanded,
                            onDismissRequest = { overflowExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.open_in_browser)) },
                                onClick = {
                                    overflowExpanded = false
                                    handlers.onOpenInBrowser()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.share_chapter)) },
                                onClick = {
                                    overflowExpanded = false
                                    handlers.onShareChapterUrl()
                                },
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = state.bottomBarVisible && !previewEffective,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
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
                        if (state.hasMultiplePages) {
                            ReaderSeekBar(
                                progress = state.seekProgress,
                                onProgressChange = handlers.onSeekProgressChange,
                                onProgressChangeFinished = handlers.onSeekProgressFinished,
                                leftPageText = state.leftPageText,
                                rightPageText = state.rightPageText,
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
    DropdownMenu(
        expanded = true,
        onDismissRequest = handlers.onMenuDismiss,
    ) {
        when (buttonId) {
            ReaderBottomButtonId.ReadingMode -> {
                ReadingModeType.entries.forEach { mode ->
                    val selected = mode.flagValue == state.selectedReadingModeFlag
                    DropdownMenuItem(
                        text = { Text(stringResource(mode.stringRes)) },
                        trailingIcon =
                            if (selected) {
                                { Icon(Icons.Outlined.Check, contentDescription = null) }
                            } else {
                                null
                            },
                        onClick = {
                            handlers.onMenuDismiss()
                            handlers.onSelectReadingModeFlag(mode.flagValue)
                        },
                    )
                }
            }
            ReaderBottomButtonId.Rotation -> {
                OrientationType.entries.forEach { orientation ->
                    val selected = orientation.flagValue == state.selectedOrientationFlag
                    DropdownMenuItem(
                        text = { Text(stringResource(orientation.stringRes)) },
                        trailingIcon =
                            if (selected) {
                                { Icon(Icons.Outlined.Check, contentDescription = null) }
                            } else {
                                null
                            },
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
                    val selected = layout.value == state.selectedPageLayoutValue
                    DropdownMenuItem(
                        text = { Text(stringResource(layout.stringRes)) },
                        trailingIcon =
                            if (selected) {
                                { Icon(Icons.Outlined.Check, contentDescription = null) }
                            } else {
                                null
                            },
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
