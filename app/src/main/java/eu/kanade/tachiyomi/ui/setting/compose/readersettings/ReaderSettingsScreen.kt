package eu.kanade.tachiyomi.ui.setting.compose.readersettings

import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import androidx.preference.PreferenceManager
import com.fredporciuncula.flow.preferences.FlowSharedPreferences
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.preference.PreferenceValues
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.data.preference.TypeSafeSharedPreferences
import eu.kanade.tachiyomi.ui.reader.settings.FlashColor
import eu.kanade.tachiyomi.ui.reader.settings.OrientationType
import eu.kanade.tachiyomi.ui.reader.settings.PageLayout
import eu.kanade.tachiyomi.ui.reader.settings.ReaderBackgroundColor
import eu.kanade.tachiyomi.ui.reader.settings.ReaderBottomButton
import eu.kanade.tachiyomi.ui.reader.settings.ReadingModeType
import eu.kanade.tachiyomi.ui.reader.viewer.ViewerNavigation
import eu.kanade.tachiyomi.ui.setting.compose.CategoryHeader
import eu.kanade.tachiyomi.ui.setting.compose.ListPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.SwitchPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.collectAsState
import eu.kanade.tachiyomi.util.lang.addBetaTag
import eu.kanade.tachiyomi.util.system.isTablet
import kotlin.math.roundToInt
import eu.kanade.tachiyomi.data.preference.PreferenceKeys as Keys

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

@Composable
fun ReaderSettingsScreen(
    preferences: PreferencesHelper,
    onIntListClick: IntListDialogLauncher,
    onStringListClick: StringListDialogLauncher,
    onMultiSelectClick: MultiSelectDialogLauncher,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val context = LocalContext.current
    val view = LocalView.current

    val defaultReadingModePref = remember { preferences.getInt(Keys.defaultReadingMode, 2) }
    val defaultReadingMode by defaultReadingModePref.collectAsState()
    val doubleTapAnimSpeedPref = remember { preferences.doubleTapAnimSpeed() }
    val doubleTapAnimSpeed by doubleTapAnimSpeedPref.collectAsState()
    val pageTransitionsPref = remember { preferences.pageTransitions() }
    val pageTransitions by pageTransitionsPref.collectAsState()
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
    val fullscreenPref = remember { preferences.fullscreen() }
    val fullscreen by fullscreenPref.collectAsState()
    val keepScreenOnPref = remember { preferences.keepScreenOn() }
    val keepScreenOn by keepScreenOnPref.collectAsState()
    val showPageNumberPref = remember { preferences.showPageNumber() }
    val showPageNumber by showPageNumberPref.collectAsState()
    val landscapeCutoutBehaviorPref = remember { preferences.landscapeCutoutBehavior() }
    val landscapeCutoutBehavior by landscapeCutoutBehaviorPref.collectAsState()

    val flashOnPageChangePref = remember { preferences.flashOnPageChange() }
    val flashOnPageChange by flashOnPageChangePref.collectAsState()
    val flashDurationMillisPref = remember { preferences.flashDurationMillis() }
    val flashDurationMillis by flashDurationMillisPref.collectAsState()
    val flashPageIntervalPref = remember { preferences.flashPageInterval() }
    val flashPageInterval by flashPageIntervalPref.collectAsState()
    val flashColorPref = remember { preferences.flashColor() }
    val flashColor by flashColorPref.collectAsState()

    val flowPrefs =
        remember(context) {
            FlowSharedPreferences(TypeSafeSharedPreferences(PreferenceManager.getDefaultSharedPreferences(context)))
        }
    val skipReadPref = remember(flowPrefs) { flowPrefs.getBoolean(Keys.skipRead, false) }
    val skipRead by skipReadPref.collectAsState()
    val skipFilteredPref = remember(flowPrefs) { flowPrefs.getBoolean(Keys.skipFiltered, true) }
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
    val webtoonEnableZoomOutPref = remember { preferences.webtoonEnableZoomOut() }
    val webtoonEnableZoomOut by webtoonEnableZoomOutPref.collectAsState()

    val readWithVolumeKeysPref = remember { preferences.readWithVolumeKeys() }
    val readWithVolumeKeys by readWithVolumeKeysPref.collectAsState()
    val readWithVolumeKeysInvertedPref = remember { preferences.readWithVolumeKeysInverted() }
    val readWithVolumeKeysInverted by readWithVolumeKeysInvertedPref.collectAsState()
    val readerVerticalSeekbarModesPref = remember { preferences.readerVerticalSeekbarModes() }
    val readerVerticalSeekbarModes by readerVerticalSeekbarModesPref.collectAsState()
    val readerVerticalSeekbarHeightPercentPref = remember { preferences.readerVerticalSeekbarHeightPercent() }
    val readerVerticalSeekbarHeightPercent by readerVerticalSeekbarHeightPercentPref.collectAsState()
    val readerVerticalSeekbarDockLeftPref = remember { preferences.readerVerticalSeekbarDockLeft() }
    val readerVerticalSeekbarDockLeft by readerVerticalSeekbarDockLeftPref.collectAsState()

    val preloadSizePref = remember { preferences.preloadSize() }
    val preloadSize by preloadSizePref.collectAsState()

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

    val readingModeOptions = ReadingModeType.entries.drop(1)
    val readingModeEntries = readingModeOptions.map { stringResource(it.stringRes) }
    val readingModeValues = readingModeOptions.map { it.flagValue }

    val doubleTapEntries =
        listOf(
            stringResource(R.string.no_animation),
            stringResource(R.string.fast),
            stringResource(R.string.normal),
        )
    val doubleTapValues = listOf(1, 250, 500)

    val bottomButtonOptions = ReaderBottomButton.entries
    val bottomButtonEntries = bottomButtonOptions.map { stringResource(it.stringRes) }
    val bottomButtonValues = bottomButtonOptions.map { it.value }

    val orientationOptions = OrientationType.entries.drop(1)
    val orientationEntries = orientationOptions.map { stringResource(it.stringRes) }
    val orientationValues = orientationOptions.map { it.flagValue }

    val readerThemeOptions = ReaderBackgroundColor.entries
    val readerThemeEntries = readerThemeOptions.map { stringResource(it.longStringRes ?: it.stringRes) }
    val readerThemeValues = readerThemeOptions.map { it.prefValue }

    val landscapeCutoutEntries =
        listOf(
            stringResource(R.string.pad_cutout_areas),
            stringResource(R.string.ignore_cutout_areas),
        )
    val landscapeCutoutValues = listOf(0, 1)

    val flashColorEntries =
        listOf(
            stringResource(R.string.flash_black),
            stringResource(R.string.flash_white),
            stringResource(R.string.flash_white_then_black),
        )
    val flashColorValues =
        listOf(
            FlashColor.BLACK.name,
            FlashColor.WHITE.name,
            FlashColor.WHITE_BLACK.name,
        )

    val readerNavEntries = remember(context) { context.resources.getStringArray(R.array.reader_nav).toList() }
    val readerNavValues = readerNavEntries.indices.toList()

    val tappingInvertEntries =
        listOf(
            stringResource(R.string.none),
            stringResource(R.string.horizontally),
            stringResource(R.string.vertically),
            stringResource(R.string.both_axes),
        )
    val tappingInvertModes =
        listOf(
            ViewerNavigation.TappingInvertMode.NONE,
            ViewerNavigation.TappingInvertMode.HORIZONTAL,
            ViewerNavigation.TappingInvertMode.VERTICAL,
            ViewerNavigation.TappingInvertMode.BOTH,
        )
    val tappingInvertValues = tappingInvertModes.map { it.name }

    val imageScaleEntries =
        listOf(
            stringResource(R.string.fit_screen),
            stringResource(R.string.stretch),
            stringResource(R.string.fit_width),
            stringResource(R.string.fit_height),
            stringResource(R.string.original_size),
            stringResource(R.string.smart_fit),
        )
    val imageScaleValues = (1..6).toList()

    val pagerCutoutEntries =
        listOf(
            stringResource(R.string.pad_cutout_areas),
            stringResource(R.string.start_past_cutout),
            stringResource(R.string.ignore_cutout_areas),
        )
    val pagerCutoutValues = (0..2).toList()

    val zoomStartEntries =
        listOf(
            stringResource(R.string.automatic),
            stringResource(R.string.left),
            stringResource(R.string.right),
            stringResource(R.string.center),
        )
    val zoomStartValues = (1..4).toList()

    val pageLayoutOptions = PageLayout.entries
    val pageLayoutEntries = pageLayoutOptions.map { stringResource(it.fullStringRes) }
    val pageLayoutValues = pageLayoutOptions.map { it.value }

    val hideThresholdOptions = PreferenceValues.ReaderHideThreshold.entries
    val hideThresholdEntries = hideThresholdOptions.map { stringResource(it.titleResId) }
    val hideThresholdValues = hideThresholdOptions.map { it.name }

    val webtoonPageLayoutOptions = arrayOf(PageLayout.SINGLE_PAGE, PageLayout.SPLIT_PAGES)
    val webtoonPageLayoutEntries = webtoonPageLayoutOptions.map { stringResource(it.fullStringRes) }
    val webtoonPageLayoutValues = webtoonPageLayoutOptions.map { it.webtoonValue }

    val seekbarModeOptions = ReadingModeType.entries.filter { it != ReadingModeType.DEFAULT }
    val seekbarModeEntries = seekbarModeOptions.map { stringResource(it.stringRes) }
    val seekbarModeValues = seekbarModeOptions.map { it.prefValue.toString() }

    val pageLayoutTitle = stringResource(R.string.page_layout).addBetaTag(context).toString()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = "category_general") {
            CategoryHeader(title = stringResource(R.string.general))
        }
        item(key = Keys.defaultReadingMode) {
            val title = stringResource(R.string.default_reading_mode)
            ListPreferenceRow(
                title = title,
                summary = summaryFor(readingModeValues, readingModeEntries, defaultReadingMode),
                onClick = {
                    onIntListClick(
                        title,
                        null,
                        readingModeEntries,
                        readingModeValues,
                        defaultReadingMode,
                    ) { defaultReadingModePref.set(it) }
                },
            )
        }
        item(key = Keys.doubleTapAnimationSpeed) {
            val title = stringResource(R.string.double_tap_anim_speed)
            ListPreferenceRow(
                title = title,
                summary = summaryFor(doubleTapValues, doubleTapEntries, doubleTapAnimSpeed),
                onClick = {
                    onIntListClick(
                        title,
                        null,
                        doubleTapEntries,
                        doubleTapValues,
                        doubleTapAnimSpeed,
                    ) { doubleTapAnimSpeedPref.set(it) }
                },
            )
        }
        item(key = Keys.enableTransitions) {
            SwitchPreferenceRow(
                title = stringResource(R.string.animate_page_transitions),
                checked = pageTransitions,
                onCheckedChange = { pageTransitionsPref.set(it) },
            )
        }
        item(key = Keys.readerShowFullMenuOnTap) {
            SwitchPreferenceRow(
                title = stringResource(R.string.show_full_menu_on_tap),
                summary = stringResource(R.string.show_full_menu_on_tap_summary),
                checked = readerShowFullMenuOnTap,
                onCheckedChange = { readerShowFullMenuOnTapPref.set(it) },
            )
        }
        item(key = Keys.readerBottomButtons) {
            val title = stringResource(R.string.display_buttons_bottom_reader)
            val allSelection = stringResource(R.string.display_options)
            ListPreferenceRow(
                title = title,
                summary =
                    multiSummary(
                        entries = bottomButtonEntries,
                        values = bottomButtonValues,
                        current = readerBottomButtons,
                        allText = allSelection,
                    ),
                onClick = {
                    onMultiSelectClick(
                        title,
                        bottomButtonEntries,
                        bottomButtonValues,
                        readerBottomButtons,
                        allSelection,
                        true,
                        true,
                    ) { readerBottomButtonsPref.set(it) }
                },
            )
        }
        item(key = "info_certain_buttons_can_be_found") {
            ReaderInfoRow(text = stringResource(R.string.certain_buttons_can_be_found))
        }

        item(key = "category_display") {
            CategoryHeader(title = stringResource(R.string.display))
        }
        item(key = Keys.defaultOrientationType) {
            val title = stringResource(R.string.default_orientation)
            ListPreferenceRow(
                title = title,
                summary = summaryFor(orientationValues, orientationEntries, defaultOrientationType),
                onClick = {
                    onIntListClick(
                        title,
                        null,
                        orientationEntries,
                        orientationValues,
                        defaultOrientationType,
                    ) { defaultOrientationTypePref.set(it) }
                },
            )
        }
        item(key = Keys.readerTheme) {
            val title = stringResource(R.string.background_color)
            ListPreferenceRow(
                title = title,
                summary = summaryFor(readerThemeValues, readerThemeEntries, readerTheme),
                onClick = {
                    onIntListClick(
                        title,
                        null,
                        readerThemeEntries,
                        readerThemeValues,
                        readerTheme,
                    ) { readerThemePref.set(it) }
                },
            )
        }
        item(key = Keys.fullscreen) {
            SwitchPreferenceRow(
                title = stringResource(R.string.fullscreen),
                checked = fullscreen,
                onCheckedChange = { fullscreenPref.set(it) },
            )
        }
        item(key = Keys.keepScreenOn) {
            SwitchPreferenceRow(
                title = stringResource(R.string.keep_screen_on),
                checked = keepScreenOn,
                onCheckedChange = { keepScreenOnPref.set(it) },
            )
        }
        item(key = Keys.showPageNumber) {
            SwitchPreferenceRow(
                title = stringResource(R.string.show_page_number),
                checked = showPageNumber,
                onCheckedChange = { showPageNumberPref.set(it) },
            )
        }
        if (showLandscapeCutout) {
            item(key = "landscape_cutout_behavior") {
                val title =
                    "${stringResource(R.string.cutout_area_behavior)} (${stringResource(R.string.landscape)})"
                ListPreferenceRow(
                    title = title,
                    summary = summaryFor(landscapeCutoutValues, landscapeCutoutEntries, landscapeCutoutBehavior),
                    onClick = {
                        onIntListClick(
                            title,
                            null,
                            landscapeCutoutEntries,
                            landscapeCutoutValues,
                            landscapeCutoutBehavior,
                        ) { landscapeCutoutBehaviorPref.set(it) }
                    },
                )
            }
        }

        item(key = "category_e_ink") {
            CategoryHeader(title = stringResource(R.string.e_ink))
        }
        item(key = Keys.flashOnPageChange) {
            SwitchPreferenceRow(
                title = stringResource(R.string.flash_page_on_change),
                summary = stringResource(R.string.flash_page_on_change_summary),
                checked = flashOnPageChange,
                onCheckedChange = { flashOnPageChangePref.set(it) },
            )
        }
        if (flashOnPageChange) {
            item(key = Keys.flashDurationMillis) {
                ReaderSliderPreferenceRow(
                    title = stringResource(R.string.flash_duration),
                    value = flashDurationMillis,
                    entryValues = (100..1500 step 100).toList(),
                    valueFormatter = { "${it}ms" },
                    onValueChange = { flashDurationMillisPref.set(it) },
                )
            }
            item(key = Keys.flashPageInterval) {
                ReaderSliderPreferenceRow(
                    title = stringResource(R.string.flash_page_interval),
                    value = flashPageInterval,
                    entryValues = (1..10).toList(),
                    valueFormatter = { context.resources.getQuantityString(R.plurals.pages_plural, it, it) },
                    onValueChange = { flashPageIntervalPref.set(it) },
                )
            }
            item(key = Keys.flashColor) {
                val title = stringResource(R.string.flash_with)
                ListPreferenceRow(
                    title = title,
                    summary = summaryFor(flashColorValues, flashColorEntries, flashColor.name),
                    onClick = {
                        onStringListClick(
                            title,
                            null,
                            flashColorEntries,
                            flashColorValues,
                            flashColor.name,
                        ) { flashColorPref.set(FlashColor.valueOf(it)) }
                    },
                )
            }
        }

        item(key = "category_reading") {
            CategoryHeader(title = stringResource(R.string.reading))
        }
        item(key = Keys.skipRead) {
            SwitchPreferenceRow(
                title = stringResource(R.string.skip_read_chapters),
                checked = skipRead,
                onCheckedChange = { skipReadPref.set(it) },
            )
        }
        item(key = Keys.skipFiltered) {
            SwitchPreferenceRow(
                title = stringResource(R.string.skip_filtered_chapters),
                checked = skipFiltered,
                onCheckedChange = { skipFilteredPref.set(it) },
            )
        }
        item(key = "skip_dupe") {
            SwitchPreferenceRow(
                title = stringResource(R.string.skip_dupe_chapters),
                checked = skipDupe,
                onCheckedChange = { skipDupePref.set(it) },
            )
        }
        item(key = Keys.alwaysShowChapterTransition) {
            SwitchPreferenceRow(
                title = stringResource(R.string.always_show_chapter_transition),
                summary = stringResource(R.string.if_disabled_transition_will_skip),
                checked = alwaysShowChapterTransition,
                onCheckedChange = { alwaysShowChapterTransitionPref.set(it) },
            )
        }

        item(key = "category_paged") {
            CategoryHeader(title = stringResource(R.string.paged))
        }
        item(key = Keys.navigationModePager) {
            val title = stringResource(R.string.tap_zones)
            ListPreferenceRow(
                title = title,
                summary = summaryFor(readerNavValues, readerNavEntries, navigationModePager),
                onClick = {
                    onIntListClick(
                        title,
                        null,
                        readerNavEntries,
                        readerNavValues,
                        navigationModePager,
                    ) { navigationModePagerPref.set(it) }
                },
            )
        }
        item(key = Keys.pagerNavInverted) {
            val title = stringResource(R.string.invert_tapping)
            ListPreferenceRow(
                title = title,
                summary = summaryFor(tappingInvertValues, tappingInvertEntries, pagerNavInverted.name),
                onClick = {
                    onStringListClick(
                        title,
                        null,
                        tappingInvertEntries,
                        tappingInvertValues,
                        pagerNavInverted.name,
                    ) { pagerNavInvertedPref.set(ViewerNavigation.TappingInvertMode.valueOf(it)) }
                },
            )
        }
        item(key = Keys.imageScaleType) {
            val title = stringResource(R.string.scale_type)
            ListPreferenceRow(
                title = title,
                summary = summaryFor(imageScaleValues, imageScaleEntries, imageScaleType),
                onClick = {
                    onIntListClick(
                        title,
                        null,
                        imageScaleEntries,
                        imageScaleValues,
                        imageScaleType,
                    ) { imageScaleTypePref.set(it) }
                },
            )
        }
        if (showPagerCutout) {
            item(key = Keys.pagerCutoutBehavior) {
                val title = stringResource(R.string.cutout_area_behavior)
                ListPreferenceRow(
                    title = title,
                    summary = stringResource(R.string.cutout_behavior_only_applies),
                    onClick = {
                        onIntListClick(
                            title,
                            null,
                            pagerCutoutEntries,
                            pagerCutoutValues,
                            pagerCutoutBehavior,
                        ) { pagerCutoutBehaviorPref.set(it) }
                    },
                )
            }
        }
        if (imageScaleType == 1) {
            item(key = "landscape_zoom") {
                SwitchPreferenceRow(
                    title = stringResource(R.string.zoom_double_page_spreads),
                    checked = landscapeZoom,
                    onCheckedChange = { landscapeZoomPref.set(it) },
                )
            }
        }
        item(key = Keys.zoomStart) {
            val title = stringResource(R.string.zoom_start_position)
            ListPreferenceRow(
                title = title,
                summary = summaryFor(zoomStartValues, zoomStartEntries, zoomStart),
                onClick = {
                    onIntListClick(
                        title,
                        null,
                        zoomStartEntries,
                        zoomStartValues,
                        zoomStart,
                    ) { zoomStartPref.set(it) }
                },
            )
        }
        item(key = Keys.cropBorders) {
            SwitchPreferenceRow(
                title = stringResource(R.string.crop_borders),
                checked = cropBorders,
                onCheckedChange = { cropBordersPref.set(it) },
            )
        }
        item(key = "navigate_pan") {
            SwitchPreferenceRow(
                title = stringResource(R.string.navigate_pan),
                checked = navigateToPan,
                onCheckedChange = { navigateToPanPref.set(it) },
            )
        }
        item(key = Keys.pageLayout) {
            val dialogTitle = stringResource(R.string.page_layout)
            ListPreferenceRow(
                title = pageLayoutTitle,
                summary = summaryFor(pageLayoutValues, pageLayoutEntries, pageLayout),
                onClick = {
                    onIntListClick(
                        pageLayoutTitle,
                        dialogTitle,
                        pageLayoutEntries,
                        pageLayoutValues,
                        pageLayout,
                    ) { pageLayoutPref.set(it) }
                },
            )
        }
        if (pageLayout == PageLayout.AUTOMATIC.value) {
            item(key = "info_automatic_can_still_switch") {
                ReaderInfoRow(text = stringResource(R.string.automatic_can_still_switch))
            }
            item(key = Keys.automaticSplitsPage) {
                SwitchPreferenceRow(
                    title = stringResource(R.string.split_double_pages_portrait),
                    checked = automaticSplitsPage,
                    onCheckedChange = { automaticSplitsPagePref.set(it) },
                )
            }
        }
        if (pageLayout != PageLayout.SINGLE_PAGE.value) {
            item(key = Keys.invertDoublePages) {
                SwitchPreferenceRow(
                    title = stringResource(R.string.invert_double_pages),
                    checked = invertDoublePages,
                    onCheckedChange = { invertDoublePagesPref.set(it) },
                )
            }
        }

        item(key = "category_long_strip") {
            CategoryHeader(title = stringResource(R.string.long_strip))
        }
        item(key = Keys.navigationModeWebtoon) {
            val title = stringResource(R.string.tap_zones)
            ListPreferenceRow(
                title = title,
                summary = summaryFor(readerNavValues, readerNavEntries, navigationModeWebtoon),
                onClick = {
                    onIntListClick(
                        title,
                        null,
                        readerNavEntries,
                        readerNavValues,
                        navigationModeWebtoon,
                    ) { navigationModeWebtoonPref.set(it) }
                },
            )
        }
        item(key = Keys.webtoonNavInverted) {
            val title = stringResource(R.string.invert_tapping)
            ListPreferenceRow(
                title = title,
                summary = summaryFor(tappingInvertValues, tappingInvertEntries, webtoonNavInverted.name),
                onClick = {
                    onStringListClick(
                        title,
                        null,
                        tappingInvertEntries,
                        tappingInvertValues,
                        webtoonNavInverted.name,
                    ) { webtoonNavInvertedPref.set(ViewerNavigation.TappingInvertMode.valueOf(it)) }
                },
            )
        }
        item(key = "reader_hide_threshold") {
            val title = stringResource(R.string.pref_hide_threshold)
            ListPreferenceRow(
                title = title,
                summary = summaryFor(hideThresholdValues, hideThresholdEntries, webtoonReaderHideThreshold.name),
                onClick = {
                    onStringListClick(
                        title,
                        null,
                        hideThresholdEntries,
                        hideThresholdValues,
                        webtoonReaderHideThreshold.name,
                    ) { webtoonReaderHideThresholdPref.set(PreferenceValues.ReaderHideThreshold.valueOf(it)) }
                },
            )
        }
        item(key = Keys.cropBordersWebtoon) {
            SwitchPreferenceRow(
                title = stringResource(R.string.crop_borders),
                checked = cropBordersWebtoon,
                onCheckedChange = { cropBordersWebtoonPref.set(it) },
            )
        }
        item(key = Keys.webtoonSidePadding) {
            ReaderSliderPreferenceRow(
                title = stringResource(R.string.pref_webtoon_side_padding),
                value = webtoonSidePadding,
                entryValues = (0..30 step 5).toList(),
                valueFormatter = { if (it == 0) context.getString(R.string.none) else "$it%" },
                onValueChange = { webtoonSidePaddingPref.set(it) },
            )
        }
        item(key = Keys.webtoonPageLayout) {
            val title = stringResource(R.string.page_layout)
            ListPreferenceRow(
                title = title,
                summary = summaryFor(webtoonPageLayoutValues, webtoonPageLayoutEntries, webtoonPageLayout),
                onClick = {
                    onIntListClick(
                        title,
                        title,
                        webtoonPageLayoutEntries,
                        webtoonPageLayoutValues,
                        webtoonPageLayout,
                    ) { webtoonPageLayoutPref.set(it) }
                },
            )
        }
        item(key = Keys.webtoonInvertDoublePages) {
            SwitchPreferenceRow(
                title = stringResource(R.string.invert_double_pages),
                checked = webtoonInvertDoublePages,
                onCheckedChange = { webtoonInvertDoublePagesPref.set(it) },
            )
        }
        item(key = Keys.webtoonEnableZoomOut) {
            SwitchPreferenceRow(
                title = stringResource(R.string.enable_zoom_out),
                checked = webtoonEnableZoomOut,
                onCheckedChange = { webtoonEnableZoomOutPref.set(it) },
            )
        }

        item(key = "category_navigation") {
            CategoryHeader(title = stringResource(R.string.navigation))
        }
        item(key = Keys.readWithVolumeKeys) {
            SwitchPreferenceRow(
                title = stringResource(R.string.volume_keys),
                checked = readWithVolumeKeys,
                onCheckedChange = { readWithVolumeKeysPref.set(it) },
            )
        }
        if (readWithVolumeKeys) {
            item(key = Keys.readWithVolumeKeysInverted) {
                SwitchPreferenceRow(
                    title = stringResource(R.string.invert_volume_keys),
                    checked = readWithVolumeKeysInverted,
                    onCheckedChange = { readWithVolumeKeysInvertedPref.set(it) },
                )
            }
        }
        item(key = Keys.readerVerticalSeekbarModes) {
            val title = stringResource(R.string.vertical_seekbar)
            ListPreferenceRow(
                title = title,
                summary =
                    multiSummary(
                        entries = seekbarModeEntries,
                        values = seekbarModeValues,
                        current = readerVerticalSeekbarModes,
                        emptyText = stringResource(R.string.none),
                    ),
                onClick = {
                    onMultiSelectClick(
                        title,
                        seekbarModeEntries,
                        seekbarModeValues,
                        readerVerticalSeekbarModes,
                        null,
                        false,
                        false,
                    ) { readerVerticalSeekbarModesPref.set(it) }
                },
            )
        }
        if (readerVerticalSeekbarModes.isNotEmpty()) {
            item(key = Keys.readerVerticalSeekbarHeightPercent) {
                ReaderSliderPreferenceRow(
                    title = stringResource(R.string.vertical_seekbar_height),
                    value = readerVerticalSeekbarHeightPercent,
                    entryValues = (60..100 step 5).toList(),
                    valueFormatter = { "$it%" },
                    onValueChange = { readerVerticalSeekbarHeightPercentPref.set(it) },
                )
            }
            item(key = Keys.readerVerticalSeekbarDockLeft) {
                ReaderDockRow(
                    title = stringResource(R.string.vertical_seekbar_dock_left),
                    dockLeft = readerVerticalSeekbarDockLeft,
                    onDockLeftChange = { readerVerticalSeekbarDockLeftPref.set(it) },
                )
            }
        }

        item(key = "category_downloading") {
            CategoryHeader(title = stringResource(R.string.downloading))
        }
        item(key = Keys.preloadSize) {
            ReaderSliderPreferenceRow(
                title = stringResource(R.string.page_preload_amount),
                value = preloadSize,
                entryValues = (4..20 step 2).toList(),
                summary = stringResource(R.string.amount_of_pages_to_preload),
                valueFormatter = { context.resources.getQuantityString(R.plurals.pages_plural, it, it) },
                onValueChange = { preloadSizePref.set(it) },
            )
        }

        item(key = "category_actions") {
            CategoryHeader(title = stringResource(R.string.actions))
        }
        item(key = Keys.readWithLongTap) {
            SwitchPreferenceRow(
                title = stringResource(R.string.show_on_long_press),
                checked = readWithLongTap,
                onCheckedChange = { readWithLongTapPref.set(it) },
            )
        }
        item(key = "create_folder_per_manga") {
            SwitchPreferenceRow(
                title = stringResource(R.string.save_pages_separately),
                summary = stringResource(R.string.create_folders_by_manga_title),
                checked = folderPerManga,
                onCheckedChange = { folderPerMangaPref.set(it) },
            )
        }
    }
}

private fun hasPagerCutout(view: View): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
    val cutout = view.rootWindowInsets?.displayCutout ?: return false
    return cutout.safeInsetTop != null || cutout.safeInsetBottom != null
}

private fun <T> summaryFor(
    values: List<T>,
    entries: List<String>,
    current: T,
): String = entries.getOrNull(values.indexOf(current)) ?: ""

private fun multiSummary(
    entries: List<String>,
    values: List<String>,
    current: Set<String>,
    emptyText: String? = null,
    allText: String? = null,
): String {
    var result =
        values.mapIndexedNotNull { index, value ->
            entries.getOrNull(index)?.takeIf { value in current }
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

@Composable
private fun ReaderInfoRow(
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_info_outline_24dp),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ReaderSliderPreferenceRow(
    title: String,
    value: Int,
    entryValues: List<Int>,
    valueFormatter: (Int) -> String,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
) {
    var sliderValue by remember(value) { mutableFloatStateOf(value.toFloat()) }
    val valueRange = entryValues.first().toFloat()..entryValues.last().toFloat()
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueFormatter(sliderValue.roundToInt()),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (!summary.isNullOrBlank()) {
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = sliderValue.coerceIn(valueRange),
            onValueChange = {
                sliderValue = it
                onValueChange(it.roundToInt())
            },
            onValueChangeFinished = { onValueChange(sliderValue.roundToInt()) },
            valueRange = valueRange,
            steps = (entryValues.size - 2).coerceAtLeast(0),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ReaderDockRow(
    title: String,
    dockLeft: Boolean,
    onDockLeftChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val leftText = stringResource(R.string.left)
    val rightText = stringResource(R.string.right)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            if (dockLeft) {
                Button(onClick = { onDockLeftChange(true) }) {
                    Text(text = leftText)
                }
            } else {
                OutlinedButton(onClick = { onDockLeftChange(true) }) {
                    Text(text = leftText)
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            if (dockLeft) {
                OutlinedButton(onClick = { onDockLeftChange(false) }) {
                    Text(text = rightText)
                }
            } else {
                Button(onClick = { onDockLeftChange(false) }) {
                    Text(text = rightText)
                }
            }
        }
    }
}
