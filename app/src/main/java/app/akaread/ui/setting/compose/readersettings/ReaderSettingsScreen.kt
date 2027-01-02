package app.akaread.ui.setting.compose.readersettings

import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.View
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import app.akaread.R
import app.akaread.data.preference.PreferenceValues
import app.akaread.data.preference.PreferencesHelper
import app.akaread.ui.reader.input.ReaderKeymapCodec
import app.akaread.ui.reader.settings.AutoWebtoonMode
import app.akaread.ui.reader.settings.FlashColor
import app.akaread.ui.reader.settings.OrientationType
import app.akaread.ui.reader.settings.PageLayout
import app.akaread.ui.reader.settings.ReaderBackgroundColor
import app.akaread.ui.reader.settings.ReaderBottomButton
import app.akaread.ui.reader.settings.ReadingModeType
import app.akaread.ui.reader.settings.ScheduledColorFilter
import app.akaread.ui.reader.settings.WebtoonAspectDetector
import app.akaread.ui.reader.viewer.ViewerNavigation
import app.akaread.ui.reader.viewer.webgpu.WebGpuColorizationPreset
import app.akaread.ui.reader.viewer.webgpu.WebGpuDownscaler
import app.akaread.ui.reader.viewer.webgpu.WebGpuEinkPreset
import app.akaread.ui.reader.viewer.webgpu.WebGpuTransitionAnimation
import app.akaread.ui.reader.viewer.webgpu.WebGpuUpscaler
import app.akaread.ui.setting.compose.ClickPreferenceRow
import app.akaread.ui.setting.compose.ConnectedTogglePreferenceRow
import app.akaread.ui.setting.compose.InfoBannerCard
import app.akaread.ui.setting.compose.ListPreferenceRow
import app.akaread.ui.setting.compose.MultiChoiceDialog
import app.akaread.ui.setting.compose.SegmentedPreferenceGroup
import app.akaread.ui.setting.compose.SettingsAlertDialog
import app.akaread.ui.setting.compose.SingleChoiceDialog
import app.akaread.ui.setting.compose.SliderPreferenceRow
import app.akaread.ui.setting.compose.SwitchPreferenceRow
import app.akaread.ui.setting.compose.collectAsState
import app.akaread.ui.setting.compose.rememberScrollToKeyEffect
import app.akaread.util.lang.addBetaTag
import app.akaread.util.system.isTablet
import kotlin.math.roundToInt
import app.akaread.data.preference.PreferenceKeys as Keys

typealias IntListDialogLauncher = (
    title: String,
    dialogTitle: String?,
    entries: List<String>,
    values: List<Int>,
    current: Int,
    onSelect: (Int) -> Unit,
) -> Unit

typealias StringListDialogLauncher = (
    title: String,
    dialogTitle: String?,
    entries: List<String>,
    values: List<String>,
    current: String,
    onSelect: (String) -> Unit,
) -> Unit

typealias MultiSelectDialogLauncher = (
    title: String,
    entries: List<String>,
    values: List<String>,
    current: Set<String>,
    allSelection: String?,
    allIsAlwaysSelected: Boolean,
    showAllLast: Boolean,
    onSelect: (Set<String>) -> Unit,
) -> Unit

private sealed interface ReaderPickerDialog {
    data class Single<T>(
        val title: String,
        val options: List<Pair<T, String>>,
        val selected: T,
        val onSelect: (T) -> Unit,
    ) : ReaderPickerDialog {
        @Composable
        fun Show(onDismiss: () -> Unit) {
            SingleChoiceDialog(
                title = title,
                options = options,
                selectedValue = selected,
                onDismiss = onDismiss,
                onSelect = { value ->
                    onSelect(value)
                    onDismiss()
                },
            )
        }
    }

    data class Multi(
        val title: String,
        val options: List<Pair<String, String>>,
        val selected: Set<String>,
        val allValue: String? = null,
        val allIsAlwaysSelected: Boolean = false,
        val onConfirm: (Set<String>) -> Unit,
    ) : ReaderPickerDialog
}

@Composable
fun ReaderSettingsScreen(
    preferences: PreferencesHelper,
    onIntListClick: IntListDialogLauncher = { _, _, _, _, _, _ -> },
    onStringListClick: StringListDialogLauncher = { _, _, _, _, _, _ -> },
    onMultiSelectClick: MultiSelectDialogLauncher = { _, _, _, _, _, _, _, _ -> },
    yomitanDictionarySummary: String = "",
    onImportYomitanDictionaryClick: () -> Unit = {},
    hasLoadedYomitanDictionaries: Boolean = false,
    onClearYomitanDictionariesClick: () -> Unit = {},
    srsDeckSummary: String = "",
    onExportSrsAnkiTsvClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val context = LocalContext.current
    val view = LocalView.current
    var activeDialog by remember { mutableStateOf<ReaderPickerDialog?>(null) }

    val defaultReadingModePref = remember { preferences.getInt(Keys.defaultReadingMode, 2) }
    val defaultReadingMode by defaultReadingModePref.collectAsState()
    val autoDetectWebtoonModePref = remember { preferences.autoDetectWebtoonMode() }
    val autoDetectWebtoonMode by autoDetectWebtoonModePref.collectAsState()
    val autoWebtoonAspectThresholdPref = remember { preferences.autoWebtoonAspectThreshold() }
    val autoWebtoonAspectThreshold by autoWebtoonAspectThresholdPref.collectAsState()
    val autoWebtoonOverrideSourceHintPref = remember { preferences.autoWebtoonOverrideSourceHint() }
    val autoWebtoonOverrideSourceHint by autoWebtoonOverrideSourceHintPref.collectAsState()
    val readerFoldablePosturesPref = remember { preferences.readerFoldablePostures() }
    val readerFoldablePostures by readerFoldablePosturesPref.collectAsState()
    val readerKeymapJsonPref = remember { preferences.readerKeymapJson() }
    val readerKeymapJson by readerKeymapJsonPref.collectAsState()
    val decodedKeymap = remember(readerKeymapJson) { ReaderKeymapCodec.decode(readerKeymapJson) }
    var showKeymapDialog by remember { mutableStateOf(false) }
    val doubleTapAnimSpeedPref = remember { preferences.doubleTapAnimSpeed() }
    val doubleTapAnimSpeed by doubleTapAnimSpeedPref.collectAsState()
    val showNavigationOverlayOnStartPref = remember { preferences.showNavigationOverlayOnStart() }
    val showNavigationOverlayOnStart by showNavigationOverlayOnStartPref.collectAsState()
    val pageTransitionsPref = remember { preferences.pageTransitions() }
    val pageTransitions by pageTransitionsPref.collectAsState()
    val highQualityRendererPref = remember { preferences.highQualityRenderer() }
    val highQualityRenderer by highQualityRendererPref.collectAsState()
    val webgpuUpscalerPref = remember { preferences.webgpuUpscaler() }
    val webgpuUpscaler by webgpuUpscalerPref.collectAsState()
    val webgpuDownscalerPref = remember { preferences.webgpuDownscaler() }
    val webgpuDownscaler by webgpuDownscalerPref.collectAsState()
    val webgpuTransitionAnimationPref = remember { preferences.webgpuTransitionAnimation() }
    val webgpuTransitionAnimation by webgpuTransitionAnimationPref.collectAsState()
    val webgpuAnime4kPref = remember { preferences.webgpuAnime4k() }
    val webgpuAnime4k by webgpuAnime4kPref.collectAsState()
    val webgpuAutoLevelsPref = remember { preferences.webgpuAutoLevels() }
    val webgpuAutoLevels by webgpuAutoLevelsPref.collectAsState()
    val webgpuAutoLevelsWhiteThresholdPref = remember { preferences.webgpuAutoLevelsWhiteThreshold() }
    val webgpuAutoLevelsWhiteThreshold by webgpuAutoLevelsWhiteThresholdPref.collectAsState()
    val webgpuAutoLevelsStrengthPref = remember { preferences.webgpuAutoLevelsStrength() }
    val webgpuAutoLevelsStrength by webgpuAutoLevelsStrengthPref.collectAsState()
    val webgpuColorizationPresetPref = remember { preferences.webgpuColorizationPreset() }
    val webgpuColorizationPreset by webgpuColorizationPresetPref.collectAsState()
    val webgpuEinkPresetPref = remember { preferences.webgpuEinkPreset() }
    val webgpuEinkPreset by webgpuEinkPresetPref.collectAsState()
    val readerShowFullMenuOnTapPref = remember { preferences.readerShowFullMenuOnTap() }
    val readerShowFullMenuOnTap by readerShowFullMenuOnTapPref.collectAsState()
    val readerBottomButtonsDefaults =
        remember(context) {
            ReaderBottomButton.BUTTONS_DEFAULTS
                .toMutableList()
                .apply {
                    if (context.isTablet()) {
                        add(ReaderBottomButton.ShiftDoublePage.value)
                    }
                }.toSet()
        }
    val readerBottomButtonsPref =
        remember(readerBottomButtonsDefaults) {
            preferences.getStringSet(Keys.readerBottomButtons, readerBottomButtonsDefaults)
        }
    val readerBottomButtons by readerBottomButtonsPref.collectAsState()

    val defaultOrientationTypePref = remember { preferences.defaultOrientationType() }
    val defaultOrientationType by defaultOrientationTypePref.collectAsState()
    val readerThemePref = remember { preferences.readerTheme() }
    val readerTheme by readerThemePref.collectAsState()
    val magnifyingLoupeEnabledPref = remember { preferences.magnifyingLoupeEnabled() }
    val magnifyingLoupeEnabled by magnifyingLoupeEnabledPref.collectAsState()
    val magnifyingLoupeZoomPref = remember { preferences.magnifyingLoupeZoom() }
    val magnifyingLoupeZoom by magnifyingLoupeZoomPref.collectAsState()
    val readerMicroStatusBarPref = remember { preferences.readerMicroStatusBar() }
    val readerMicroStatusBar by readerMicroStatusBarPref.collectAsState()
    val readerMicroStatusBatteryThresholdPref = remember { preferences.readerMicroStatusBatteryThreshold() }
    val readerMicroStatusBatteryThreshold by readerMicroStatusBatteryThresholdPref.collectAsState()
    val fullscreenPref = remember { preferences.fullscreen() }
    val fullscreen by fullscreenPref.collectAsState()
    val keepScreenOnPref = remember { preferences.keepScreenOn() }
    val keepScreenOn by keepScreenOnPref.collectAsState()
    val showPageNumberPref = remember { preferences.showPageNumber() }
    val showPageNumber by showPageNumberPref.collectAsState()
    val landscapeCutoutBehaviorPref = remember { preferences.landscapeCutoutBehavior() }
    val landscapeCutoutBehavior by landscapeCutoutBehaviorPref.collectAsState()
    val scheduledColorFilterPref = remember { preferences.scheduledColorFilter() }
    val scheduledColorFilter by scheduledColorFilterPref.collectAsState()
    val scheduledColorFilterStartPref = remember { preferences.scheduledColorFilterStart() }
    val scheduledColorFilterStart by scheduledColorFilterStartPref.collectAsState()
    val scheduledColorFilterEndPref = remember { preferences.scheduledColorFilterEnd() }
    val scheduledColorFilterEnd by scheduledColorFilterEndPref.collectAsState()

    val flashOnPageChangePref = remember { preferences.flashOnPageChange() }
    val flashOnPageChange by flashOnPageChangePref.collectAsState()
    val flashDurationMillisPref = remember { preferences.flashDurationMillis() }
    val flashDurationMillis by flashDurationMillisPref.collectAsState()
    val flashPageIntervalPref = remember { preferences.flashPageInterval() }
    val flashPageInterval by flashPageIntervalPref.collectAsState()
    val flashColorPref = remember { preferences.flashColor() }
    val flashColor by flashColorPref.collectAsState()
    val epdWaveformControlPref = remember { preferences.epdWaveformControl() }
    val epdWaveformControl by epdWaveformControlPref.collectAsState()
    val epdPreferRegalPref = remember { preferences.epdPreferRegal() }
    val epdPreferRegal by epdPreferRegalPref.collectAsState()
    val epdFullRefreshIntervalPref = remember { preferences.epdFullRefreshInterval() }
    val epdFullRefreshInterval by epdFullRefreshIntervalPref.collectAsState()
    val frontlightEdgeGesturesPref = remember { preferences.frontlightEdgeGestures() }
    val frontlightEdgeGestures by frontlightEdgeGesturesPref.collectAsState()

    val readerBackgroundMusicEnabledPref = remember { preferences.readerBackgroundMusicEnabled() }
    val readerBackgroundMusicEnabled by readerBackgroundMusicEnabledPref.collectAsState()
    val readerBackgroundMusicVolumePref = remember { preferences.readerBackgroundMusicVolume() }
    val readerBackgroundMusicVolume by readerBackgroundMusicVolumePref.collectAsState()

    val skipReadPref = remember { preferences.getBooleanPref(Keys.skipRead, false) }
    val skipRead by skipReadPref.collectAsState()
    val skipFilteredPref = remember { preferences.getBooleanPref(Keys.skipFiltered, true) }
    val skipFiltered by skipFilteredPref.collectAsState()
    val skipDupePref = remember { preferences.skipDupe() }
    val skipDupe by skipDupePref.collectAsState()
    val alwaysShowChapterTransitionPref = remember { preferences.alwaysShowChapterTransition() }
    val alwaysShowChapterTransition by alwaysShowChapterTransitionPref.collectAsState()

    val navigationModePagerPref = remember { preferences.navigationModePager() }
    val navigationModePager by navigationModePagerPref.collectAsState()
    val pagerNavInvertedPref = remember { preferences.pagerNavInverted() }
    val pagerNavInverted by pagerNavInvertedPref.collectAsState()
    val imageScaleTypePref = remember { preferences.imageScaleType() }
    val imageScaleType by imageScaleTypePref.collectAsState()
    val pagerCutoutBehaviorPref = remember { preferences.pagerCutoutBehavior() }
    val pagerCutoutBehavior by pagerCutoutBehaviorPref.collectAsState()
    val landscapeZoomPref = remember { preferences.landscapeZoom() }
    val landscapeZoom by landscapeZoomPref.collectAsState()
    val zoomStartPref = remember { preferences.zoomStart() }
    val zoomStart by zoomStartPref.collectAsState()
    val cropBordersPref = remember { preferences.cropBorders() }
    val cropBorders by cropBordersPref.collectAsState()
    val navigateToPanPref = remember { preferences.navigateToPan() }
    val navigateToPan by navigateToPanPref.collectAsState()
    val pageLayoutPref = remember { preferences.pageLayout() }
    val pageLayout by pageLayoutPref.collectAsState()
    val automaticSplitsPagePref = remember { preferences.automaticSplitsPage() }
    val automaticSplitsPage by automaticSplitsPagePref.collectAsState()
    val invertDoublePagesPref = remember { preferences.invertDoublePages() }
    val invertDoublePages by invertDoublePagesPref.collectAsState()
    val virtualBlankPageAtStartPref = remember { preferences.virtualBlankPageAtStart() }
    val virtualBlankPageAtStart by virtualBlankPageAtStartPref.collectAsState()
    val bookFoldShadowEnabledPref = remember { preferences.bookFoldShadowEnabled() }
    val bookFoldShadowEnabled by bookFoldShadowEnabledPref.collectAsState()
    val bookFoldShadowIntensityPref = remember { preferences.bookFoldShadowIntensity() }
    val bookFoldShadowIntensity by bookFoldShadowIntensityPref.collectAsState()
    val doublePageSpreadGapDpPref = remember { preferences.doublePageSpreadGapDp() }
    val doublePageSpreadGapDp by doublePageSpreadGapDpPref.collectAsState()
    val dualPageRotateToFitPref = remember { preferences.dualPageRotateToFit() }
    val dualPageRotateToFit by dualPageRotateToFitPref.collectAsState()
    val dualPageRotateToFitInvertPref = remember { preferences.dualPageRotateToFitInvert() }
    val dualPageRotateToFitInvert by dualPageRotateToFitInvertPref.collectAsState()
    val guidedViewEnabledPref = remember { preferences.guidedViewEnabled() }
    val guidedViewEnabled by guidedViewEnabledPref.collectAsState()
    val owOcrEndpointUrlPref = remember { preferences.owOcrEndpointUrl() }
    val owOcrEndpointUrl by owOcrEndpointUrlPref.collectAsState()
    var showOwOcrUrlDialog by remember { mutableStateOf(false) }

    val navigationModeWebtoonPref = remember { preferences.navigationModeWebtoon() }
    val navigationModeWebtoon by navigationModeWebtoonPref.collectAsState()
    val webtoonNavInvertedPref = remember { preferences.webtoonNavInverted() }
    val webtoonNavInverted by webtoonNavInvertedPref.collectAsState()
    val webtoonReaderHideThresholdPref = remember { preferences.webtoonReaderHideThreshold() }
    val webtoonReaderHideThreshold by webtoonReaderHideThresholdPref.collectAsState()
    val cropBordersWebtoonPref = remember { preferences.cropBordersWebtoon() }
    val cropBordersWebtoon by cropBordersWebtoonPref.collectAsState()
    val webtoonSidePaddingPref = remember { preferences.webtoonSidePadding() }
    val webtoonSidePadding by webtoonSidePaddingPref.collectAsState()
    val webtoonPageLayoutPref = remember { preferences.webtoonPageLayout() }
    val webtoonPageLayout by webtoonPageLayoutPref.collectAsState()
    val webtoonInvertDoublePagesPref = remember { preferences.webtoonInvertDoublePages() }
    val webtoonInvertDoublePages by webtoonInvertDoublePagesPref.collectAsState()
    val dualPageRotateToFitWebtoonPref = remember { preferences.dualPageRotateToFitWebtoon() }
    val dualPageRotateToFitWebtoon by dualPageRotateToFitWebtoonPref.collectAsState()
    val dualPageRotateToFitInvertWebtoonPref = remember { preferences.dualPageRotateToFitInvertWebtoon() }
    val dualPageRotateToFitInvertWebtoon by dualPageRotateToFitInvertWebtoonPref.collectAsState()
    val webtoonDoubleTapZoomEnabledPref = remember { preferences.webtoonDoubleTapZoomEnabled() }
    val webtoonDoubleTapZoomEnabled by webtoonDoubleTapZoomEnabledPref.collectAsState()
    val webtoonEnableZoomOutPref = remember { preferences.webtoonEnableZoomOut() }
    val webtoonEnableZoomOut by webtoonEnableZoomOutPref.collectAsState()

    val readWithVolumeKeysPref = remember { preferences.readWithVolumeKeys() }
    val readWithVolumeKeys by readWithVolumeKeysPref.collectAsState()
    val readWithVolumeKeysInvertedPref = remember { preferences.readWithVolumeKeysInverted() }
    val readWithVolumeKeysInverted by readWithVolumeKeysInvertedPref.collectAsState()
    val readerBackToPreviousPagePref = remember { preferences.readerBackToPreviousPage() }
    val readerBackToPreviousPage by readerBackToPreviousPagePref.collectAsState()
    val readerVerticalSeekbarModesPref = remember { preferences.readerVerticalSeekbarModes() }
    val readerVerticalSeekbarModes by readerVerticalSeekbarModesPref.collectAsState()
    val readerVerticalSeekbarHeightPercentPref = remember { preferences.readerVerticalSeekbarHeightPercent() }
    val readerVerticalSeekbarHeightPercent by readerVerticalSeekbarHeightPercentPref.collectAsState()
    val readerVerticalSeekbarDockLeftPref = remember { preferences.readerVerticalSeekbarDockLeft() }
    val readerVerticalSeekbarDockLeft by readerVerticalSeekbarDockLeftPref.collectAsState()

    val preloadSizePref = remember { preferences.preloadSize() }
    val preloadSize by preloadSizePref.collectAsState()
    val loadAheadOnlyOverWifiPref = remember { preferences.loadAheadOnlyOverWifi() }
    val loadAheadOnlyOverWifi by loadAheadOnlyOverWifiPref.collectAsState()

    val readWithLongTapPref = remember { preferences.readWithLongTap() }
    val readWithLongTap by readWithLongTapPref.collectAsState()
    val folderPerMangaPref = remember { preferences.folderPerManga() }
    val folderPerManga by folderPerMangaPref.collectAsState()

    val showLandscapeCutout =
        remember(context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                context
                    .getSystemService<DisplayManager>()
                    ?.getDisplay(Display.DEFAULT_DISPLAY)
                    ?.cutout != null
            } else {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
            }
        }
    var showPagerCutout by remember(view) { mutableStateOf(hasPagerCutout(view)) }
    DisposableEffect(view) {
        view.post { showPagerCutout = hasPagerCutout(view) }
        onDispose { }
    }

    val readingModeOptions = ReadingModeType.entries.drop(1).map { it.flagValue to stringResource(it.stringRes) }
    val autoWebtoonModeOptions = AutoWebtoonMode.entries.map { it.prefValue to stringResource(it.stringRes) }
    val doubleTapOptions =
        listOf(
            1 to stringResource(R.string.no_animation),
            250 to stringResource(R.string.fast),
            500 to stringResource(R.string.normal),
        )
    val bottomButtonOptions = ReaderBottomButton.entries.map { it.value to stringResource(it.stringRes) }
    val orientationOptions = OrientationType.entries.drop(1).map { it.flagValue to stringResource(it.stringRes) }
    val readerThemeOptions =
        ReaderBackgroundColor.entries.map { it.prefValue to stringResource(it.longStringRes ?: it.stringRes) }
    val landscapeCutoutOptions =
        listOf(
            0 to stringResource(R.string.pad_cutout_areas),
            1 to stringResource(R.string.ignore_cutout_areas),
        )
    val flashColorOptions =
        listOf(
            FlashColor.BLACK.name to stringResource(R.string.flash_black),
            FlashColor.WHITE.name to stringResource(R.string.flash_white),
            FlashColor.WHITE_BLACK.name to stringResource(R.string.flash_white_then_black),
        )
    val readerNavEntries = remember(context) { context.resources.getStringArray(R.array.reader_nav).toList() }
    val readerNavOptions = readerNavEntries.mapIndexed { idx, label -> idx to label }
    val tappingInvertOptions =
        listOf(
            ViewerNavigation.TappingInvertMode.NONE.name to stringResource(R.string.none),
            ViewerNavigation.TappingInvertMode.HORIZONTAL.name to stringResource(R.string.horizontally),
            ViewerNavigation.TappingInvertMode.VERTICAL.name to stringResource(R.string.vertically),
            ViewerNavigation.TappingInvertMode.BOTH.name to stringResource(R.string.both_axes),
        )
    val imageScaleOptions =
        listOf(
            1 to stringResource(R.string.fit_screen),
            2 to stringResource(R.string.stretch),
            3 to stringResource(R.string.fit_width),
            4 to stringResource(R.string.fit_height),
            5 to stringResource(R.string.original_size),
            6 to stringResource(R.string.smart_fit),
        )
    val pagerCutoutOptions =
        listOf(
            0 to stringResource(R.string.pad_cutout_areas),
            1 to stringResource(R.string.start_past_cutout),
            2 to stringResource(R.string.ignore_cutout_areas),
        )
    val zoomStartOptions =
        listOf(
            1 to stringResource(R.string.automatic),
            2 to stringResource(R.string.left),
            3 to stringResource(R.string.right),
            4 to stringResource(R.string.center),
        )
    val pageLayoutOptions = PageLayout.entries.map { it.value to stringResource(it.fullStringRes) }
    val hideThresholdOptions =
        PreferenceValues.ReaderHideThreshold.entries.map { it.name to stringResource(it.titleResId) }
    val webtoonPageLayoutOptions =
        listOf(
            PageLayout.SINGLE_PAGE.webtoonValue to stringResource(PageLayout.SINGLE_PAGE.fullStringRes),
            PageLayout.SPLIT_PAGES.webtoonValue to stringResource(PageLayout.SPLIT_PAGES.fullStringRes),
        )
    val seekbarModeOptions =
        ReadingModeType.entries
            .filter { it != ReadingModeType.DEFAULT }
            .map { it.prefValue.toString() to stringResource(it.stringRes) }
    val seekbarDockOptions =
        listOf(
            true to stringResource(R.string.left),
            false to stringResource(R.string.right),
        )

    val pageLayoutTitle = stringResource(R.string.page_layout).addBetaTag(context).toString()

    val webgpuUpscalerOptions =
        listOf(
            WebGpuUpscaler.entries[0].prefValue to stringResource(R.string.webgpu_sampler_catmull_rom),
            WebGpuUpscaler.entries[1].prefValue to stringResource(R.string.webgpu_sampler_box),
        )
    val webgpuDownscalerOptions =
        listOf(
            WebGpuDownscaler.entries[0].prefValue to stringResource(R.string.webgpu_sampler_box),
            WebGpuDownscaler.entries[1].prefValue to stringResource(R.string.webgpu_sampler_catmull_rom),
        )
    val webgpuTransitionOptions =
        WebGpuTransitionAnimation.entries.map { it.prefValue }.zip(
            listOf(
                stringResource(R.string.webgpu_transition_basic),
                stringResource(R.string.webgpu_transition_flip),
                stringResource(R.string.webgpu_transition_flip_left),
                stringResource(R.string.webgpu_transition_flip_right),
                stringResource(R.string.webgpu_transition_stack_left),
                stringResource(R.string.webgpu_transition_stack_right),
                stringResource(R.string.webgpu_transition_stack_up),
                stringResource(R.string.webgpu_transition_stack_down),
                stringResource(R.string.webgpu_transition_sphere),
                stringResource(R.string.webgpu_transition_cube_inside),
                stringResource(R.string.webgpu_transition_cube_outside),
                stringResource(R.string.webgpu_transition_fade),
                stringResource(R.string.webgpu_transition_fade_white),
                stringResource(R.string.webgpu_transition_none),
            ),
        )
    val webgpuColorizationOptions =
        listOf(
            WebGpuColorizationPreset.NONE.prefValue to stringResource(R.string.webgpu_colorization_none),
            WebGpuColorizationPreset.PALE_YELLOW_BROWN.prefValue to stringResource(R.string.webgpu_colorization_pale_yellow_brown),
            WebGpuColorizationPreset.BLUE_CARNATION.prefValue to stringResource(R.string.webgpu_colorization_blue_carnation),
            WebGpuColorizationPreset.VIOLET_BROWN.prefValue to stringResource(R.string.webgpu_colorization_violet_brown),
        )
    val webgpuEinkOptions =
        listOf(
            WebGpuEinkPreset.NONE.prefValue to stringResource(R.string.webgpu_eink_none),
            WebGpuEinkPreset.KALEIDO_3.prefValue to stringResource(R.string.webgpu_eink_kaleido_3),
            WebGpuEinkPreset.GRAYSCALE_DITHER.prefValue to stringResource(R.string.webgpu_eink_grayscale_dither),
        )
    val scheduleTimeOptions = remember { ScheduledColorFilter.halfHourOptions() }

    val listState = rememberLazyListState()
    val keyToIndex =
        remember(pageLayout) {
            buildMap {
                put("category_general", 0)
                put(Keys.defaultReadingMode, 0)
                put(Keys.doubleTapAnimationSpeed, 0)
                put(Keys.showNavigationOverlayOnStart, 0)
                put(Keys.enableTransitions, 0)
                put(Keys.highQualityRenderer, 0)
                put(Keys.webgpuUpscaler, 0)
                put(Keys.webgpuDownscaler, 0)
                put(Keys.webgpuTransitionAnimation, 0)
                put(Keys.webgpuAnime4k, 0)
                put(Keys.webgpuAutoLevels, 0)
                put(Keys.webgpuAutoLevelsWhiteThreshold, 0)
                put(Keys.webgpuAutoLevelsStrength, 0)
                put(Keys.webgpuColorizationPreset, 0)
                put(Keys.webgpuEinkPreset, 0)
                put(Keys.readerShowFullMenuOnTap, 0)
                put(Keys.readerBottomButtons, 0)
                put(Keys.autoDetectWebtoonMode, 0)
                put(Keys.autoWebtoonAspectThreshold, 0)
                put(Keys.autoWebtoonOverrideSourceHint, 0)
                put("info_certain_buttons_can_be_found", 1)
                put("category_display", 2)
                put(Keys.defaultOrientationType, 2)
                put(Keys.readerTheme, 2)
                put(Keys.readerFoldablePostures, 2)
                put(Keys.magnifyingLoupeEnabled, 2)
                put(Keys.magnifyingLoupeZoom, 2)
                put(Keys.readerMicroStatusBar, 2)
                put(Keys.readerMicroStatusBatteryThreshold, 2)
                put(Keys.fullscreen, 2)
                put(Keys.keepScreenOn, 2)
                put(Keys.showPageNumber, 2)
                put("landscape_cutout_behavior", 2)
                put(Keys.scheduledColorFilter, 2)
                put(Keys.scheduledColorFilterStart, 2)
                put(Keys.scheduledColorFilterEnd, 2)
                put("category_e_ink", 3)
                put(Keys.flashOnPageChange, 3)
                put(Keys.flashDurationMillis, 3)
                put(Keys.flashPageInterval, 3)
                put(Keys.flashColor, 3)
                put(Keys.epdWaveformControl, 3)
                put(Keys.epdPreferRegal, 3)
                put(Keys.epdFullRefreshInterval, 3)
                put(Keys.frontlightEdgeGestures, 3)
                put("category_audio", 4)
                put(Keys.readerBackgroundMusicEnabled, 4)
                put(Keys.readerBackgroundMusicVolume, 4)
                put("category_reading", 5)
                put(Keys.skipRead, 5)
                put(Keys.skipFiltered, 5)
                put("skip_dupe", 5)
                put(Keys.alwaysShowChapterTransition, 5)
                put("category_paged", 6)
                put(Keys.navigationModePager, 6)
                put(Keys.pagerNavInverted, 6)
                put(Keys.imageScaleType, 6)
                put(Keys.pagerCutoutBehavior, 6)
                put("landscape_zoom", 6)
                put(Keys.zoomStart, 6)
                put(Keys.cropBorders, 6)
                put("navigate_pan", 6)
                put(Keys.pageLayout, 6)
                put(Keys.automaticSplitsPage, 6)
                put(Keys.invertDoublePages, 6)
                put(Keys.virtualBlankPageAtStart, 6)
                put(Keys.bookFoldShadowEnabled, 6)
                put(Keys.bookFoldShadowIntensity, 6)
                put(Keys.doublePageSpreadGapDp, 6)
                put(Keys.dualPageRotateToFit, 6)
                put(Keys.dualPageRotateToFitInvert, 6)
                put(Keys.guidedViewEnabled, 6)
                var nextIdx = 7
                if (pageLayout == PageLayout.AUTOMATIC.value) {
                    put("info_automatic_can_still_switch", nextIdx++)
                }
                put("category_long_strip", nextIdx)
                put(Keys.navigationModeWebtoon, nextIdx)
                put(Keys.webtoonNavInverted, nextIdx)
                put("reader_hide_threshold", nextIdx)
                put(Keys.cropBordersWebtoon, nextIdx)
                put(Keys.webtoonSidePadding, nextIdx)
                put(Keys.webtoonPageLayout, nextIdx)
                put(Keys.webtoonInvertDoublePages, nextIdx)
                put(Keys.dualPageRotateToFitWebtoon, nextIdx)
                put(Keys.dualPageRotateToFitInvertWebtoon, nextIdx)
                put(Keys.webtoonDoubleTapZoomEnabled, nextIdx)
                put(Keys.webtoonEnableZoomOut, nextIdx++)
                put("category_navigation", nextIdx)
                put(Keys.readWithVolumeKeys, nextIdx)
                put(Keys.readWithVolumeKeysInverted, nextIdx)
                put(Keys.readerBackToPreviousPage, nextIdx)
                put(Keys.readerKeymapJson, nextIdx)
                put(Keys.readerVerticalSeekbarModes, nextIdx)
                put(Keys.readerVerticalSeekbarHeightPercent, nextIdx)
                put(Keys.readerVerticalSeekbarDockLeft, nextIdx++)
                put("category_downloading", nextIdx)
                put(Keys.preloadSize, nextIdx)
                put(Keys.loadAheadOnlyOverWifi, nextIdx++)
                put("category_actions", nextIdx)
                put(Keys.readWithLongTap, nextIdx)
                put("create_folder_per_manga", nextIdx++)
                put("category_ocr", nextIdx)
                put("import_yomitan_dictionary", nextIdx)
                put("clear_yomitan_dictionaries", nextIdx)
                put("export_srs_anki_tsv", nextIdx)
                put(Keys.owOcrEndpointUrl, nextIdx)
            }
        }
    val highlightedKey = rememberScrollToKeyEffect(listState, keyToIndex)

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                top = contentPadding.calculateTopPadding() + 4.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp,
            ),
    ) {
        item(key = "group_reader_general") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.general),
                headerHighlighted = highlightedKey == "category_general",
            ) {
                item { shapes ->
                    val title = stringResource(R.string.default_reading_mode)
                    ListPreferenceRow(
                        title = title,
                        summary = readingModeOptions.firstOrNull { it.first == defaultReadingMode }?.second.orEmpty(),
                        onClick = {
                            activeDialog =
                                ReaderPickerDialog.Single(title, readingModeOptions, defaultReadingMode) {
                                    defaultReadingModePref.set(it)
                                }
                        },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.defaultReadingMode,
                    )
                }
                item { shapes ->
                    val title = stringResource(R.string.posture_auto_webtoon_title)
                    ListPreferenceRow(
                        title = title,
                        summary = autoWebtoonModeOptions.firstOrNull { it.first == autoDetectWebtoonMode }?.second.orEmpty(),
                        onClick = {
                            activeDialog =
                                ReaderPickerDialog.Single(title, autoWebtoonModeOptions, autoDetectWebtoonMode) {
                                    autoDetectWebtoonModePref.set(it)
                                }
                        },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.autoDetectWebtoonMode,
                    )
                }
                if (AutoWebtoonMode.fromPreference(autoDetectWebtoonMode) != AutoWebtoonMode.OFF) {
                    item { shapes ->
                        val clampedThreshold = WebtoonAspectDetector.clampThreshold(autoWebtoonAspectThreshold)
                        SliderPreferenceRow(
                            title = stringResource(R.string.posture_auto_webtoon_threshold),
                            value = clampedThreshold,
                            valueRange = WebtoonAspectDetector.MIN_THRESHOLD..WebtoonAspectDetector.MAX_THRESHOLD,
                            steps = 11,
                            valueLabel = String.format(java.util.Locale.US, "%.1fx", clampedThreshold),
                            onValueChange = {
                                autoWebtoonAspectThresholdPref.set(
                                    WebtoonAspectDetector.clampThreshold((it * 10f).roundToInt() / 10f),
                                )
                            },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.autoWebtoonAspectThreshold,
                        )
                    }
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.posture_auto_webtoon_override_source),
                            summary = stringResource(R.string.posture_auto_webtoon_override_source_summary),
                            checked = autoWebtoonOverrideSourceHint,
                            onCheckedChange = { autoWebtoonOverrideSourceHintPref.set(it) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.autoWebtoonOverrideSourceHint,
                        )
                    }
                }
                item { shapes ->
                    ConnectedTogglePreferenceRow(
                        title = stringResource(R.string.double_tap_anim_speed),
                        options = doubleTapOptions,
                        selectedValue = doubleTapAnimSpeed,
                        onSelect = { doubleTapAnimSpeedPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.doubleTapAnimationSpeed,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.pref_show_navigation_mode),
                        summary = stringResource(R.string.pref_show_navigation_mode_summary),
                        checked = showNavigationOverlayOnStart,
                        onCheckedChange = { showNavigationOverlayOnStartPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.showNavigationOverlayOnStart,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.animate_page_transitions),
                        checked = pageTransitions,
                        onCheckedChange = { pageTransitionsPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.enableTransitions,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.high_quality_renderer),
                        summary = stringResource(R.string.high_quality_renderer_summary),
                        checked = highQualityRenderer,
                        onCheckedChange = { highQualityRendererPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.highQualityRenderer,
                    )
                }
                if (highQualityRenderer) {
                    item { shapes ->
                        ConnectedTogglePreferenceRow(
                            title = stringResource(R.string.webgpu_upscaler),
                            options = webgpuUpscalerOptions,
                            selectedValue = webgpuUpscaler,
                            onSelect = { webgpuUpscalerPref.set(it) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.webgpuUpscaler,
                        )
                    }
                    item { shapes ->
                        ConnectedTogglePreferenceRow(
                            title = stringResource(R.string.webgpu_downscaler),
                            options = webgpuDownscalerOptions,
                            selectedValue = webgpuDownscaler,
                            onSelect = { webgpuDownscalerPref.set(it) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.webgpuDownscaler,
                        )
                    }
                    item { shapes ->
                        val title = stringResource(R.string.webgpu_transition_animation)
                        ListPreferenceRow(
                            title = title,
                            summary = webgpuTransitionOptions.firstOrNull { it.first == webgpuTransitionAnimation }?.second.orEmpty(),
                            onClick = {
                                activeDialog =
                                    ReaderPickerDialog.Single(
                                        title,
                                        webgpuTransitionOptions,
                                        webgpuTransitionAnimation,
                                    ) { webgpuTransitionAnimationPref.set(it) }
                            },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.webgpuTransitionAnimation,
                        )
                    }
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.webgpu_anime4k),
                            summary = stringResource(R.string.webgpu_anime4k_summary),
                            checked = webgpuAnime4k,
                            onCheckedChange = { webgpuAnime4kPref.set(it) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.webgpuAnime4k,
                        )
                    }
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.webgpu_auto_levels),
                            summary = stringResource(R.string.webgpu_auto_levels_summary),
                            checked = webgpuAutoLevels,
                            onCheckedChange = { webgpuAutoLevelsPref.set(it) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.webgpuAutoLevels,
                        )
                    }
                    if (webgpuAutoLevels) {
                        item { shapes ->
                            SliderPreferenceRow(
                                title = stringResource(R.string.webgpu_auto_levels_white_threshold),
                                value = webgpuAutoLevelsWhiteThreshold.toFloat(),
                                valueRange = 76f..100f,
                                steps = 11,
                                valueLabel = "$webgpuAutoLevelsWhiteThreshold%",
                                onValueChange = { webgpuAutoLevelsWhiteThresholdPref.set(((it / 2f).roundToInt() * 2).coerceIn(76, 100)) },
                                shapes = shapes,
                                highlighted = highlightedKey == Keys.webgpuAutoLevelsWhiteThreshold,
                            )
                        }
                        item { shapes ->
                            SliderPreferenceRow(
                                title = stringResource(R.string.webgpu_auto_levels_strength),
                                value = webgpuAutoLevelsStrength.toFloat(),
                                valueRange = 10f..100f,
                                steps = 8,
                                valueLabel = "$webgpuAutoLevelsStrength%",
                                onValueChange = { webgpuAutoLevelsStrengthPref.set(((it / 10f).roundToInt() * 10).coerceIn(10, 100)) },
                                shapes = shapes,
                                highlighted = highlightedKey == Keys.webgpuAutoLevelsStrength,
                            )
                        }
                    }
                    item { shapes ->
                        val title = stringResource(R.string.webgpu_colorization_preset)
                        ListPreferenceRow(
                            title = title,
                            summary = webgpuColorizationOptions.firstOrNull { it.first == webgpuColorizationPreset }?.second.orEmpty(),
                            onClick = {
                                activeDialog =
                                    ReaderPickerDialog.Single(
                                        title,
                                        webgpuColorizationOptions,
                                        webgpuColorizationPreset,
                                    ) { webgpuColorizationPresetPref.set(it) }
                            },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.webgpuColorizationPreset,
                        )
                    }
                    item { shapes ->
                        val title = stringResource(R.string.webgpu_eink_preset)
                        ListPreferenceRow(
                            title = title,
                            summary = webgpuEinkOptions.firstOrNull { it.first == webgpuEinkPreset }?.second.orEmpty(),
                            onClick = {
                                activeDialog =
                                    ReaderPickerDialog.Single(
                                        title,
                                        webgpuEinkOptions,
                                        webgpuEinkPreset,
                                    ) { webgpuEinkPresetPref.set(it) }
                            },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.webgpuEinkPreset,
                        )
                    }
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.show_full_menu_on_tap),
                        summary = stringResource(R.string.show_full_menu_on_tap_summary),
                        checked = readerShowFullMenuOnTap,
                        onCheckedChange = { readerShowFullMenuOnTapPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.readerShowFullMenuOnTap,
                    )
                }
                item { shapes ->
                    val title = stringResource(R.string.display_buttons_bottom_reader)
                    val allSelection = stringResource(R.string.display_options)
                    ListPreferenceRow(
                        title = title,
                        summary =
                            multiSummary(
                                options = bottomButtonOptions,
                                current = readerBottomButtons,
                                allText = allSelection,
                            ),
                        onClick = {
                            val allSentinel = "__all_display_options__"
                            activeDialog =
                                ReaderPickerDialog.Multi(
                                    title = title,
                                    options = bottomButtonOptions + (allSentinel to allSelection),
                                    selected = readerBottomButtons,
                                    allValue = allSentinel,
                                    allIsAlwaysSelected = true,
                                    onConfirm = { selected -> readerBottomButtonsPref.set(selected - allSentinel) },
                                )
                        },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.readerBottomButtons,
                    )
                }
            }
        }

        item(key = "info_certain_buttons_can_be_found") {
            InfoBannerCard(text = stringResource(R.string.certain_buttons_can_be_found))
        }

        item(key = "group_reader_display") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.display),
                headerHighlighted = highlightedKey == "category_display",
            ) {
                item { shapes ->
                    val title = stringResource(R.string.default_orientation)
                    ListPreferenceRow(
                        title = title,
                        summary = orientationOptions.firstOrNull { it.first == defaultOrientationType }?.second.orEmpty(),
                        onClick = {
                            activeDialog =
                                ReaderPickerDialog.Single(title, orientationOptions, defaultOrientationType) {
                                    defaultOrientationTypePref.set(it)
                                }
                        },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.defaultOrientationType,
                    )
                }
                item { shapes ->
                    val title = stringResource(R.string.background_color)
                    ListPreferenceRow(
                        title = title,
                        summary = readerThemeOptions.firstOrNull { it.first == readerTheme }?.second.orEmpty(),
                        onClick = {
                            activeDialog =
                                ReaderPickerDialog.Single(title, readerThemeOptions, readerTheme) {
                                    readerThemePref.set(it)
                                }
                        },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.readerTheme,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.fullscreen),
                        checked = fullscreen,
                        onCheckedChange = { fullscreenPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.fullscreen,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.keep_screen_on),
                        checked = keepScreenOn,
                        onCheckedChange = { keepScreenOnPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.keepScreenOn,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.show_page_number),
                        checked = showPageNumber,
                        onCheckedChange = { showPageNumberPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.showPageNumber,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.posture_foldable_enable),
                        summary = stringResource(R.string.posture_foldable_enable_summary),
                        checked = readerFoldablePostures,
                        onCheckedChange = { readerFoldablePosturesPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.readerFoldablePostures,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.magnifying_loupe),
                        summary = stringResource(R.string.magnifying_loupe_summary),
                        checked = magnifyingLoupeEnabled,
                        onCheckedChange = { magnifyingLoupeEnabledPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.magnifyingLoupeEnabled,
                    )
                }
                if (magnifyingLoupeEnabled) {
                    item { shapes ->
                        val clampedZoom = magnifyingLoupeZoom.coerceIn(2f, 3f)
                        SliderPreferenceRow(
                            title = stringResource(R.string.magnifying_loupe_zoom),
                            value = clampedZoom,
                            valueRange = 2f..3f,
                            steps = 9,
                            valueLabel = String.format(java.util.Locale.US, "%.1fx", clampedZoom),
                            onValueChange = { magnifyingLoupeZoomPref.set((it * 10f).roundToInt() / 10f) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.magnifyingLoupeZoom,
                        )
                    }
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.reader_micro_status_bar),
                        summary = stringResource(R.string.reader_micro_status_bar_summary),
                        checked = readerMicroStatusBar,
                        onCheckedChange = { readerMicroStatusBarPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.readerMicroStatusBar,
                    )
                }
                if (readerMicroStatusBar) {
                    item { shapes ->
                        SliderPreferenceRow(
                            title = stringResource(R.string.reader_micro_status_battery_threshold),
                            value = readerMicroStatusBatteryThreshold.toFloat(),
                            valueRange = 5f..100f,
                            steps = 18,
                            valueLabel = "$readerMicroStatusBatteryThreshold%",
                            onValueChange = { readerMicroStatusBatteryThresholdPref.set(((it / 5f).roundToInt() * 5).coerceIn(5, 100)) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.readerMicroStatusBatteryThreshold,
                        )
                    }
                }
                if (showLandscapeCutout) {
                    item { shapes ->
                        val title =
                            "${stringResource(R.string.cutout_area_behavior)} (${stringResource(R.string.landscape)})"
                        ConnectedTogglePreferenceRow(
                            title = title,
                            options = landscapeCutoutOptions,
                            selectedValue = landscapeCutoutBehavior,
                            onSelect = { landscapeCutoutBehaviorPref.set(it) },
                            shapes = shapes,
                            highlighted = highlightedKey == "landscape_cutout_behavior",
                        )
                    }
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.scheduled_night_color_filter),
                        summary = stringResource(R.string.scheduled_night_color_filter_summary),
                        checked = scheduledColorFilter,
                        onCheckedChange = { scheduledColorFilterPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.scheduledColorFilter,
                    )
                }
                if (scheduledColorFilter) {
                    item { shapes ->
                        val title = stringResource(R.string.scheduled_night_color_filter_start)
                        ListPreferenceRow(
                            title = title,
                            summary = ScheduledColorFilter.formatMinutesOfDay(scheduledColorFilterStart),
                            onClick = {
                                activeDialog =
                                    ReaderPickerDialog.Single(
                                        title,
                                        scheduleTimeOptions,
                                        scheduledColorFilterStart,
                                    ) { scheduledColorFilterStartPref.set(it) }
                            },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.scheduledColorFilterStart,
                        )
                    }
                    item { shapes ->
                        val title = stringResource(R.string.scheduled_night_color_filter_end)
                        ListPreferenceRow(
                            title = title,
                            summary = ScheduledColorFilter.formatMinutesOfDay(scheduledColorFilterEnd),
                            onClick = {
                                activeDialog =
                                    ReaderPickerDialog.Single(
                                        title,
                                        scheduleTimeOptions,
                                        scheduledColorFilterEnd,
                                    ) { scheduledColorFilterEndPref.set(it) }
                            },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.scheduledColorFilterEnd,
                        )
                    }
                }
            }
        }

        item(key = "group_reader_e_ink") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.e_ink),
                headerHighlighted = highlightedKey == "category_e_ink",
            ) {
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.flash_page_on_change),
                        summary = stringResource(R.string.flash_page_on_change_summary),
                        checked = flashOnPageChange,
                        onCheckedChange = { flashOnPageChangePref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.flashOnPageChange,
                    )
                }
                if (flashOnPageChange) {
                    item { shapes ->
                        SliderPreferenceRow(
                            title = stringResource(R.string.flash_duration),
                            value = flashDurationMillis.toFloat(),
                            valueRange = 100f..1500f,
                            steps = 13,
                            valueLabel = "${flashDurationMillis}ms",
                            onValueChange = { flashDurationMillisPref.set((it / 100f).roundToInt() * 100) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.flashDurationMillis,
                        )
                    }
                    item { shapes ->
                        SliderPreferenceRow(
                            title = stringResource(R.string.flash_page_interval),
                            value = flashPageInterval.toFloat(),
                            valueRange = 1f..10f,
                            steps = 8,
                            valueLabel = context.resources.getQuantityString(R.plurals.pages_plural, flashPageInterval, flashPageInterval),
                            onValueChange = { flashPageIntervalPref.set(it.roundToInt()) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.flashPageInterval,
                        )
                    }
                    item { shapes ->
                        ConnectedTogglePreferenceRow(
                            title = stringResource(R.string.flash_with),
                            options = flashColorOptions,
                            selectedValue = flashColor.name,
                            onSelect = { flashColorPref.set(FlashColor.valueOf(it)) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.flashColor,
                        )
                    }
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.epd_waveform_control),
                        summary = stringResource(R.string.epd_waveform_control_summary),
                        checked = epdWaveformControl,
                        onCheckedChange = { epdWaveformControlPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.epdWaveformControl,
                    )
                }
                if (epdWaveformControl) {
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.epd_prefer_regal),
                            summary = stringResource(R.string.epd_prefer_regal_summary),
                            checked = epdPreferRegal,
                            onCheckedChange = { epdPreferRegalPref.set(it) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.epdPreferRegal,
                        )
                    }
                    item { shapes ->
                        SliderPreferenceRow(
                            title = stringResource(R.string.epd_full_refresh_interval),
                            value = epdFullRefreshInterval.toFloat(),
                            valueRange = 0f..20f,
                            steps = 19,
                            valueLabel =
                                if (epdFullRefreshInterval == 0) {
                                    stringResource(R.string.epd_full_refresh_off)
                                } else {
                                    context.resources.getQuantityString(
                                        R.plurals.pages_plural,
                                        epdFullRefreshInterval,
                                        epdFullRefreshInterval,
                                    )
                                },
                            onValueChange = { epdFullRefreshIntervalPref.set(it.roundToInt().coerceIn(0, 20)) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.epdFullRefreshInterval,
                        )
                    }
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.frontlight_edge_gestures),
                        summary = stringResource(R.string.frontlight_edge_gestures_summary),
                        checked = frontlightEdgeGestures,
                        onCheckedChange = { frontlightEdgeGesturesPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.frontlightEdgeGestures,
                    )
                }
            }
        }

        item(key = "group_reader_audio") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.background_music),
                headerHighlighted = highlightedKey == "category_audio",
            ) {
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.background_music),
                        summary = stringResource(R.string.background_music_summary),
                        checked = readerBackgroundMusicEnabled,
                        onCheckedChange = { readerBackgroundMusicEnabledPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.readerBackgroundMusicEnabled,
                    )
                }
                if (readerBackgroundMusicEnabled) {
                    item { shapes ->
                        SliderPreferenceRow(
                            title = stringResource(R.string.background_music_volume),
                            value = readerBackgroundMusicVolume.toFloat(),
                            valueRange = 0f..100f,
                            steps = 19,
                            valueLabel = "$readerBackgroundMusicVolume%",
                            onValueChange = { readerBackgroundMusicVolumePref.set((it / 5f).roundToInt() * 5) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.readerBackgroundMusicVolume,
                        )
                    }
                }
            }
        }

        item(key = "group_reader_reading") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.reading),
                headerHighlighted = highlightedKey == "category_reading",
            ) {
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.skip_read_chapters),
                        checked = skipRead,
                        onCheckedChange = { skipReadPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.skipRead,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.skip_filtered_chapters),
                        checked = skipFiltered,
                        onCheckedChange = { skipFilteredPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.skipFiltered,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.skip_dupe_chapters),
                        checked = skipDupe,
                        onCheckedChange = { skipDupePref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == "skip_dupe",
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.always_show_chapter_transition),
                        summary = stringResource(R.string.if_disabled_transition_will_skip),
                        checked = alwaysShowChapterTransition,
                        onCheckedChange = { alwaysShowChapterTransitionPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.alwaysShowChapterTransition,
                    )
                }
            }
        }

        item(key = "group_reader_paged") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.paged),
                headerHighlighted = highlightedKey == "category_paged",
            ) {
                item { shapes ->
                    val title = stringResource(R.string.tap_zones)
                    ListPreferenceRow(
                        title = title,
                        summary = readerNavOptions.firstOrNull { it.first == navigationModePager }?.second.orEmpty(),
                        onClick = {
                            activeDialog =
                                ReaderPickerDialog.Single(title, readerNavOptions, navigationModePager) {
                                    navigationModePagerPref.set(it)
                                }
                        },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.navigationModePager,
                    )
                }
                item { shapes ->
                    val title = stringResource(R.string.invert_tapping)
                    ListPreferenceRow(
                        title = title,
                        summary = tappingInvertOptions.firstOrNull { it.first == pagerNavInverted.name }?.second.orEmpty(),
                        onClick = {
                            activeDialog =
                                ReaderPickerDialog.Single(title, tappingInvertOptions, pagerNavInverted.name) {
                                    pagerNavInvertedPref.set(ViewerNavigation.TappingInvertMode.valueOf(it))
                                }
                        },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.pagerNavInverted,
                    )
                }
                item { shapes ->
                    val title = stringResource(R.string.scale_type)
                    ListPreferenceRow(
                        title = title,
                        summary = imageScaleOptions.firstOrNull { it.first == imageScaleType }?.second.orEmpty(),
                        onClick = {
                            activeDialog =
                                ReaderPickerDialog.Single(title, imageScaleOptions, imageScaleType) {
                                    imageScaleTypePref.set(it)
                                }
                        },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.imageScaleType,
                    )
                }
                if (showPagerCutout) {
                    item { shapes ->
                        val title = stringResource(R.string.cutout_area_behavior)
                        ListPreferenceRow(
                            title = title,
                            summary = pagerCutoutOptions.firstOrNull { it.first == pagerCutoutBehavior }?.second.orEmpty(),
                            onClick = {
                                activeDialog =
                                    ReaderPickerDialog.Single(title, pagerCutoutOptions, pagerCutoutBehavior) {
                                        pagerCutoutBehaviorPref.set(it)
                                    }
                            },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.pagerCutoutBehavior,
                        )
                    }
                }
                if (imageScaleType == 1) {
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.zoom_double_page_spreads),
                            checked = landscapeZoom,
                            onCheckedChange = { landscapeZoomPref.set(it) },
                            shapes = shapes,
                            highlighted = highlightedKey == "landscape_zoom",
                        )
                    }
                }
                item { shapes ->
                    val title = stringResource(R.string.zoom_start_position)
                    ListPreferenceRow(
                        title = title,
                        summary = zoomStartOptions.firstOrNull { it.first == zoomStart }?.second.orEmpty(),
                        onClick = {
                            activeDialog =
                                ReaderPickerDialog.Single(title, zoomStartOptions, zoomStart) {
                                    zoomStartPref.set(it)
                                }
                        },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.zoomStart,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.crop_borders),
                        checked = cropBorders,
                        onCheckedChange = { cropBordersPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.cropBorders,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.navigate_pan),
                        checked = navigateToPan,
                        onCheckedChange = { navigateToPanPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == "navigate_pan",
                    )
                }
                item { shapes ->
                    val dialogTitle = stringResource(R.string.page_layout)
                    ListPreferenceRow(
                        title = pageLayoutTitle,
                        summary = pageLayoutOptions.firstOrNull { it.first == pageLayout }?.second.orEmpty(),
                        onClick = {
                            activeDialog =
                                ReaderPickerDialog.Single(dialogTitle, pageLayoutOptions, pageLayout) {
                                    pageLayoutPref.set(it)
                                }
                        },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.pageLayout,
                    )
                }
                if (pageLayout == PageLayout.AUTOMATIC.value) {
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.split_double_pages_portrait),
                            checked = automaticSplitsPage,
                            onCheckedChange = { automaticSplitsPagePref.set(it) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.automaticSplitsPage,
                        )
                    }
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.book_fold_shadow),
                        summary = stringResource(R.string.book_fold_shadow_summary),
                        checked = bookFoldShadowEnabled,
                        onCheckedChange = { bookFoldShadowEnabledPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.bookFoldShadowEnabled,
                    )
                }
                if (bookFoldShadowEnabled) {
                    item { shapes ->
                        SliderPreferenceRow(
                            title = stringResource(R.string.book_fold_shadow_intensity),
                            value = bookFoldShadowIntensity.toFloat(),
                            valueRange = 10f..100f,
                            steps = 8,
                            valueLabel = "$bookFoldShadowIntensity%",
                            onValueChange = { bookFoldShadowIntensityPref.set(((it / 10f).roundToInt() * 10).coerceIn(10, 100)) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.bookFoldShadowIntensity,
                        )
                    }
                }
                if (pageLayout != PageLayout.SINGLE_PAGE.value) {
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.invert_double_pages),
                            checked = invertDoublePages,
                            onCheckedChange = { invertDoublePagesPref.set(it) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.invertDoublePages,
                        )
                    }
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.virtual_blank_page_at_start),
                            summary = stringResource(R.string.virtual_blank_page_at_start_summary),
                            checked = virtualBlankPageAtStart,
                            onCheckedChange = { virtualBlankPageAtStartPref.set(it) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.virtualBlankPageAtStart,
                        )
                    }
                    item { shapes ->
                        SliderPreferenceRow(
                            title = stringResource(R.string.double_page_spread_gap),
                            value = doublePageSpreadGapDp.toFloat(),
                            valueRange = 0f..24f,
                            steps = 11,
                            valueLabel = if (doublePageSpreadGapDp == 0) stringResource(R.string.none) else "${doublePageSpreadGapDp}dp",
                            onValueChange = { doublePageSpreadGapDpPref.set(((it / 2f).roundToInt() * 2).coerceIn(0, 24)) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.doublePageSpreadGapDp,
                        )
                    }
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.pref_page_rotate),
                        checked = dualPageRotateToFit,
                        onCheckedChange = { dualPageRotateToFitPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.dualPageRotateToFit,
                    )
                }
                if (dualPageRotateToFit) {
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.pref_page_rotate_invert),
                            checked = dualPageRotateToFitInvert,
                            onCheckedChange = { dualPageRotateToFitInvertPref.set(it) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.dualPageRotateToFitInvert,
                        )
                    }
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = "Guided view",
                        summary = "Detect manga panels and step panel-by-panel",
                        checked = guidedViewEnabled,
                        onCheckedChange = { guidedViewEnabledPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.guidedViewEnabled,
                    )
                }
            }
        }

        if (pageLayout == PageLayout.AUTOMATIC.value) {
            item(key = "info_automatic_can_still_switch") {
                InfoBannerCard(text = stringResource(R.string.automatic_can_still_switch))
            }
        }

        item(key = "group_reader_long_strip") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.long_strip),
                headerHighlighted = highlightedKey == "category_long_strip",
            ) {
                item { shapes ->
                    val title = stringResource(R.string.tap_zones)
                    ListPreferenceRow(
                        title = title,
                        summary = readerNavOptions.firstOrNull { it.first == navigationModeWebtoon }?.second.orEmpty(),
                        onClick = {
                            activeDialog =
                                ReaderPickerDialog.Single(title, readerNavOptions, navigationModeWebtoon) {
                                    navigationModeWebtoonPref.set(it)
                                }
                        },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.navigationModeWebtoon,
                    )
                }
                item { shapes ->
                    val title = stringResource(R.string.invert_tapping)
                    ListPreferenceRow(
                        title = title,
                        summary = tappingInvertOptions.firstOrNull { it.first == webtoonNavInverted.name }?.second.orEmpty(),
                        onClick = {
                            activeDialog =
                                ReaderPickerDialog.Single(title, tappingInvertOptions, webtoonNavInverted.name) {
                                    webtoonNavInvertedPref.set(ViewerNavigation.TappingInvertMode.valueOf(it))
                                }
                        },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.webtoonNavInverted,
                    )
                }
                item { shapes ->
                    val title = stringResource(R.string.pref_hide_threshold)
                    ListPreferenceRow(
                        title = title,
                        summary = hideThresholdOptions.firstOrNull { it.first == webtoonReaderHideThreshold.name }?.second.orEmpty(),
                        onClick = {
                            activeDialog =
                                ReaderPickerDialog.Single(
                                    title,
                                    hideThresholdOptions,
                                    webtoonReaderHideThreshold.name,
                                ) { webtoonReaderHideThresholdPref.set(PreferenceValues.ReaderHideThreshold.valueOf(it)) }
                        },
                        shapes = shapes,
                        highlighted = highlightedKey == "reader_hide_threshold",
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.crop_borders),
                        checked = cropBordersWebtoon,
                        onCheckedChange = { cropBordersWebtoonPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.cropBordersWebtoon,
                    )
                }
                item { shapes ->
                    SliderPreferenceRow(
                        title = stringResource(R.string.pref_webtoon_side_padding),
                        value = webtoonSidePadding.toFloat(),
                        valueRange = 0f..30f,
                        steps = 5,
                        valueLabel = if (webtoonSidePadding == 0) stringResource(R.string.none) else "$webtoonSidePadding%",
                        onValueChange = { webtoonSidePaddingPref.set((it / 5f).roundToInt() * 5) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.webtoonSidePadding,
                    )
                }
                item { shapes ->
                    ConnectedTogglePreferenceRow(
                        title = stringResource(R.string.page_layout),
                        options = webtoonPageLayoutOptions,
                        selectedValue = webtoonPageLayout,
                        onSelect = { webtoonPageLayoutPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.webtoonPageLayout,
                    )
                }
                if (webtoonPageLayout != PageLayout.SINGLE_PAGE.webtoonValue) {
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.invert_double_pages),
                            checked = webtoonInvertDoublePages,
                            onCheckedChange = { webtoonInvertDoublePagesPref.set(it) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.webtoonInvertDoublePages,
                        )
                    }
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.pref_page_rotate),
                        checked = dualPageRotateToFitWebtoon,
                        onCheckedChange = { dualPageRotateToFitWebtoonPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.dualPageRotateToFitWebtoon,
                    )
                }
                if (dualPageRotateToFitWebtoon) {
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.pref_page_rotate_invert),
                            checked = dualPageRotateToFitInvertWebtoon,
                            onCheckedChange = { dualPageRotateToFitInvertWebtoonPref.set(it) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.dualPageRotateToFitInvertWebtoon,
                        )
                    }
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.pref_double_tap_zoom),
                        checked = webtoonDoubleTapZoomEnabled,
                        onCheckedChange = { webtoonDoubleTapZoomEnabledPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.webtoonDoubleTapZoomEnabled,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.enable_zoom_out),
                        checked = webtoonEnableZoomOut,
                        onCheckedChange = { webtoonEnableZoomOutPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.webtoonEnableZoomOut,
                    )
                }
            }
        }

        item(key = "group_reader_navigation") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.navigation),
                headerHighlighted = highlightedKey == "category_navigation",
            ) {
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.volume_keys),
                        checked = readWithVolumeKeys,
                        onCheckedChange = { readWithVolumeKeysPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.readWithVolumeKeys,
                    )
                }
                if (readWithVolumeKeys) {
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.invert_volume_keys),
                            checked = readWithVolumeKeysInverted,
                            onCheckedChange = { readWithVolumeKeysInvertedPref.set(it) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.readWithVolumeKeysInverted,
                        )
                    }
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.pref_reader_back_to_previous_page),
                        summary = stringResource(R.string.pref_reader_back_to_previous_page_summary),
                        checked = readerBackToPreviousPage,
                        onCheckedChange = { readerBackToPreviousPagePref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.readerBackToPreviousPage,
                    )
                }
                item { shapes ->
                    val bindingCount = decodedKeymap.totalBindingCount()
                    val summary =
                        if (decodedKeymap.enabled && bindingCount > 0) {
                            stringResource(R.string.posture_keymap_summary_active, bindingCount)
                        } else {
                            stringResource(R.string.posture_keymap_summary_default)
                        }
                    ListPreferenceRow(
                        title = stringResource(R.string.posture_keymap_title),
                        summary = summary,
                        onClick = { showKeymapDialog = true },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.readerKeymapJson,
                    )
                }
                item { shapes ->
                    val title = stringResource(R.string.vertical_seekbar)
                    ListPreferenceRow(
                        title = title,
                        summary =
                            multiSummary(
                                options = seekbarModeOptions,
                                current = readerVerticalSeekbarModes,
                                emptyText = stringResource(R.string.none),
                            ),
                        onClick = {
                            activeDialog =
                                ReaderPickerDialog.Multi(
                                    title = title,
                                    options = seekbarModeOptions,
                                    selected = readerVerticalSeekbarModes,
                                    onConfirm = { readerVerticalSeekbarModesPref.set(it) },
                                )
                        },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.readerVerticalSeekbarModes,
                    )
                }
                if (readerVerticalSeekbarModes.isNotEmpty()) {
                    item { shapes ->
                        SliderPreferenceRow(
                            title = stringResource(R.string.vertical_seekbar_height),
                            value = readerVerticalSeekbarHeightPercent.toFloat(),
                            valueRange = 60f..100f,
                            steps = 7,
                            valueLabel = "$readerVerticalSeekbarHeightPercent%",
                            onValueChange = { readerVerticalSeekbarHeightPercentPref.set((it / 5f).roundToInt() * 5) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.readerVerticalSeekbarHeightPercent,
                        )
                    }
                    item { shapes ->
                        ConnectedTogglePreferenceRow(
                            title = stringResource(R.string.vertical_seekbar_dock_left),
                            options = seekbarDockOptions,
                            selectedValue = readerVerticalSeekbarDockLeft,
                            onSelect = { readerVerticalSeekbarDockLeftPref.set(it) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.readerVerticalSeekbarDockLeft,
                        )
                    }
                }
            }
        }

        item(key = "group_reader_downloading") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.downloading),
                headerHighlighted = highlightedKey == "category_downloading",
            ) {
                item { shapes ->
                    SliderPreferenceRow(
                        title = stringResource(R.string.page_preload_amount),
                        summary = stringResource(R.string.amount_of_pages_to_preload),
                        value = preloadSize.toFloat(),
                        valueRange = 4f..20f,
                        steps = 7,
                        valueLabel = context.resources.getQuantityString(R.plurals.pages_plural, preloadSize, preloadSize),
                        onValueChange = { preloadSizePref.set((it / 2f).roundToInt() * 2) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.preloadSize,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.pref_load_ahead_only_over_wifi),
                        summary = stringResource(R.string.pref_load_ahead_only_over_wifi_summary),
                        checked = loadAheadOnlyOverWifi,
                        onCheckedChange = { loadAheadOnlyOverWifiPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.loadAheadOnlyOverWifi,
                    )
                }
            }
        }

        item(key = "group_reader_actions") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.actions),
                headerHighlighted = highlightedKey == "category_actions",
            ) {
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.show_on_long_press),
                        checked = readWithLongTap,
                        onCheckedChange = { readWithLongTapPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.readWithLongTap,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.save_pages_separately),
                        summary = stringResource(R.string.create_folders_by_manga_title),
                        checked = folderPerManga,
                        onCheckedChange = { folderPerMangaPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == "create_folder_per_manga",
                    )
                }
            }
        }

        item(key = "group_reader_ocr") {
            SegmentedPreferenceGroup(
                title = "OCR & Dictionary",
                headerHighlighted = highlightedKey == "category_ocr",
            ) {
                item { shapes ->
                    ClickPreferenceRow(
                        title = "Import Yomitan dictionary (.zip)",
                        summary = yomitanDictionarySummary.ifBlank { "Import a Yomitan .zip dictionary" },
                        onClick = onImportYomitanDictionaryClick,
                        shapes = shapes,
                        highlighted = highlightedKey == "import_yomitan_dictionary",
                    )
                }
                if (hasLoadedYomitanDictionaries) {
                    item { shapes ->
                        ClickPreferenceRow(
                            title = "Clear Yomitan dictionaries",
                            summary = "Remove imported dictionaries from device",
                            onClick = onClearYomitanDictionariesClick,
                            shapes = shapes,
                            highlighted = highlightedKey == "clear_yomitan_dictionaries",
                        )
                    }
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = "Export SRS deck (Anki TSV)",
                        summary = srsDeckSummary.ifBlank { "Export saved vocabulary cards as Anki TSV" },
                        onClick = onExportSrsAnkiTsvClick,
                        shapes = shapes,
                        highlighted = highlightedKey == "export_srs_anki_tsv",
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = "OwOCR server URL",
                        summary = owOcrEndpointUrl.ifBlank { "Not configured" },
                        onClick = { showOwOcrUrlDialog = true },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.owOcrEndpointUrl,
                    )
                }
            }
        }
    }

    when (val dialog = activeDialog) {
        is ReaderPickerDialog.Single<*> -> {
            dialog.Show(onDismiss = { activeDialog = null })
        }
        is ReaderPickerDialog.Multi -> {
            MultiChoiceDialog(
                title = dialog.title,
                options = dialog.options,
                selectedValues = dialog.selected,
                allValue = dialog.allValue,
                allIsAlwaysSelected = dialog.allIsAlwaysSelected,
                onConfirm = { values ->
                    dialog.onConfirm(values)
                    activeDialog = null
                },
                onDismiss = { activeDialog = null },
            )
        }
        null -> Unit
    }

    if (showKeymapDialog) {
        ReaderKeymapEditorDialog(
            initialKeymap = decodedKeymap,
            onSave = { updated ->
                readerKeymapJsonPref.set(ReaderKeymapCodec.encode(updated))
            },
            onDismiss = { showKeymapDialog = false },
        )
    }

    if (showOwOcrUrlDialog) {
        var draftUrl by remember(owOcrEndpointUrl) { mutableStateOf(owOcrEndpointUrl) }
        SettingsAlertDialog(
            title = "OwOCR server URL",
            onDismiss = { showOwOcrUrlDialog = false },
            text = {
                OutlinedTextField(
                    value = draftUrl,
                    onValueChange = { draftUrl = it },
                    singleLine = true,
                    placeholder = { Text("http://127.0.0.1:7331/ocr") },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        owOcrEndpointUrlPref.set(draftUrl.trim())
                        showOwOcrUrlDialog = false
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showOwOcrUrlDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

private fun hasPagerCutout(view: View): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
    val cutout = view.rootWindowInsets?.displayCutout ?: return false
    return cutout.safeInsetTop > 0 || cutout.safeInsetBottom > 0
}

private fun multiSummary(
    options: List<Pair<String, String>>,
    current: Set<String>,
    emptyText: String? = null,
    allText: String? = null,
): String {
    var result =
        options.mapNotNull { (value, label) ->
            label.takeIf { value in current }
        }
    if (result.isEmpty()) {
        if (allText != null) return allText
        return emptyText ?: ""
    }
    if (allText != null) {
        result = result + allText
    }
    return result.joinToString()
}
