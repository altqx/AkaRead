package eu.kanade.tachiyomi.ui.reader.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.presentation.reader.ReaderBottomBar
import eu.kanade.tachiyomi.presentation.reader.ReaderBottomButtonId
import eu.kanade.tachiyomi.presentation.reader.ReaderBottomButtonUi
import eu.kanade.tachiyomi.presentation.reader.ReaderSeekBar
import eu.kanade.tachiyomi.presentation.reader.ReaderSettingsSheetContent
import eu.kanade.tachiyomi.presentation.reader.ReaderSettingsState
import eu.kanade.tachiyomi.presentation.reader.ReaderSettingsTab
import eu.kanade.tachiyomi.presentation.reader.ReaderTopBar
import eu.kanade.tachiyomi.ui.reader.settings.FlashColor
import eu.kanade.tachiyomi.ui.reader.viewer.ViewerNavigation

class ReaderComposeChromeState {
    var topBarVisible by mutableStateOf(false)
    var bottomBarVisible by mutableStateOf(false)
    var title by mutableStateOf("")
    var subtitle by mutableStateOf<String?>(null)
    var bottomButtons by mutableStateOf<List<ReaderBottomButtonUi>>(emptyList())
    var showShiftInTopBar by mutableStateOf(false)
    var shiftTopIconRes by mutableStateOf(R.drawable.ic_page_next_outline_24dp)

    var seekProgress by mutableStateOf(0f)
    var seekTotalPages by mutableStateOf(1)
    var leftPageText by mutableStateOf<String?>(null)
    var rightPageText by mutableStateOf<String?>(null)
    var hasMultiplePages by mutableStateOf(true)
    var isPreviousLoading by mutableStateOf(false)
    var isNextLoading by mutableStateOf(false)
    var isLoadingAdjacent by mutableStateOf(false)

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
    val onShiftDoublePageTop: () -> Unit = {},
    val onSeekProgressChange: (Float) -> Unit = {},
    val onSeekProgressFinished: () -> Unit = {},
    val onPreviousChapter: () -> Unit = {},
    val onNextChapter: () -> Unit = {},
    val onSettingsDismiss: () -> Unit = {},
    val onSettingsTabSelected: (ReaderSettingsTab) -> Unit = {},
    val onPreviewToggle: () -> Unit = {},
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
    val onCropBordersChange: (Boolean) -> Unit = {},
    val onCropBordersWebtoonChange: (Boolean) -> Unit = {},
    val onPageTransitionsChange: (Boolean) -> Unit = {},
    val onInvertDoublePagesChange: (Boolean) -> Unit = {},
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
        if (state.topBarVisible && !previewEffective) {
            ReaderTopBar(
                title = state.title,
                subtitle = state.subtitle,
                onBack = handlers.onBack,
                onTitleClick = handlers.onTitleClick,
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                if (state.showShiftInTopBar) {
                    IconButton(onClick = handlers.onShiftDoublePageTop) {
                        Icon(
                            painter = painterResource(state.shiftTopIconRes),
                            contentDescription = stringResource(R.string.shift_double_pages),
                        )
                    }
                }
            }
        }

        if (state.bottomBarVisible) {
            ReaderBottomBar(
                buttons = state.bottomButtons,
                onButtonClick = { handlers.onBottomButton(it.id) },
                modifier = Modifier.align(Alignment.BottomCenter),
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
                            enabled = !state.isLoadingAdjacent,
                        )
                    }
                },
            )
        }

        if (state.settingsVisible) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = handlers.onSettingsDismiss,
                sheetState = sheetState,
                scrimColor =
                    if (previewEffective) {
                        Color.Transparent
                    } else {
                        androidx.compose.material3.MaterialTheme.colorScheme.scrim
                            .copy(alpha = 0.32f)
                    },
            ) {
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
                        onPreviewToggle = handlers.onPreviewToggle,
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
                        onFlashEnabledChange = handlers.onFlashEnabledChange,
                        onFlashDurationChange = handlers.onFlashDurationChange,
                        onFlashIntervalChange = handlers.onFlashIntervalChange,
                        onFlashColorChange = handlers.onFlashColorChange,
                        onCropBordersChange = handlers.onCropBordersChange,
                        onCropBordersWebtoonChange = handlers.onCropBordersWebtoonChange,
                        onPageTransitionsChange = handlers.onPageTransitionsChange,
                        onInvertDoublePagesChange = handlers.onInvertDoublePagesChange,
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
                        onWebtoonEnableZoomOutChange = handlers.onWebtoonEnableZoomOutChange,
                        onWebtoonPageLayoutChange = handlers.onWebtoonPageLayoutChange,
                    )
                }
            }
        }
    }
}
