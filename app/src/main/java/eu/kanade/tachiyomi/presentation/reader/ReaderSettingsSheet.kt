package eu.kanade.tachiyomi.presentation.reader

import android.content.res.Configuration
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.reader.settings.FlashColor
import eu.kanade.tachiyomi.ui.reader.settings.OrientationType
import eu.kanade.tachiyomi.ui.reader.settings.PageLayout
import eu.kanade.tachiyomi.ui.reader.settings.ReaderBackgroundColor
import eu.kanade.tachiyomi.ui.reader.settings.ReadingModeType
import eu.kanade.tachiyomi.ui.reader.viewer.ViewerNavigation
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import kotlin.math.roundToInt

enum class ReaderSettingsTab(
    @StringRes val labelRes: Int,
) {
    General(R.string.general),
    Paged(R.string.paged),
    Filter(R.string.filter),
}

enum class ReaderColorFilterMode(
    val prefValue: Int,
    @StringRes val labelRes: Int,
) {
    Default(0, R.string.default_value),
    Multiply(1, R.string.multiply),
    Screen(2, R.string.screen),
    Overlay(3, R.string.overlay),
    Dodge(4, R.string.dodge_lighten),
    Burn(5, R.string.burn_darken),
    ;

    companion object {
        fun availableEntries(): List<ReaderColorFilterMode> =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                entries
            } else {
                listOf(Default, Multiply, Screen)
            }

        fun fromPrefValue(value: Int): ReaderColorFilterMode = entries.firstOrNull { it.prefValue == value } ?: Default
    }
}

data class ReaderSettingsState(
    val brightness: Float = 0f,
    val customBrightnessEnabled: Boolean = false,
    val colorFilterEnabled: Boolean = false,
    val colorFilterMode: Int = 0,
    val red: Float = 0f,
    val green: Float = 0f,
    val blue: Float = 0f,
    val alpha: Float = 0f,
    val grayscale: Boolean = false,
    val inverted: Boolean = false,
    val showPageNumber: Boolean = true,
    val fullscreen: Boolean = true,
    val keepScreenOn: Boolean = true,
    val showFullMenuOnTap: Boolean = false,
    val alwaysShowChapterTransition: Boolean = false,
    val flashEnabled: Boolean = false,
    val flashDurationMillis: Int = 100,
    val flashInterval: Int = 1,
    val flashColor: FlashColor = FlashColor.BLACK,
    val cropBorders: Boolean = false,
    val cropBordersWebtoon: Boolean = false,
    val pageTransitions: Boolean = true,
    val invertDoublePages: Boolean = false,
    val navigationModePager: Int = 0,
    val navigationModeWebtoon: Int = 0,
    val pagerNavInverted: ViewerNavigation.TappingInvertMode = ViewerNavigation.TappingInvertMode.NONE,
    val webtoonNavInverted: ViewerNavigation.TappingInvertMode = ViewerNavigation.TappingInvertMode.NONE,
    val isWebtoon: Boolean = false,
    val readingMode: Int = 0,
    val orientation: Int = 0,
    val backgroundColor: Int = 2,
    val imageScaleType: Int = 1,
    val zoomStart: Int = 1,
    val landscapeZoom: Boolean = false,
    val navigateToPan: Boolean = true,
    val pageLayout: Int = PageLayout.AUTOMATIC.value,
    val pagerCutoutBehavior: Int = 0,
    val landscapeCutoutBehavior: Int = 0,
    val webtoonSidePadding: Int = 0,
    val webtoonEnableZoomOut: Boolean = false,
    val webtoonPageLayout: Int = 0,
) {
    companion object {
        const val BRIGHTNESS_MIN: Float = -75f
        const val BRIGHTNESS_MAX: Float = 100f
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderSettingsSheetContent(
    state: ReaderSettingsState,
    selectedTab: ReaderSettingsTab,
    onTabSelected: (ReaderSettingsTab) -> Unit,
    modifier: Modifier = Modifier,
    @StringRes pagedTabLabelRes: Int = R.string.paged,
    isPreviewActive: Boolean = false,
    onPreviewToggle: () -> Unit = {},
    onOpenGlobalSettings: () -> Unit = {},
    onCustomBrightnessEnabledChange: (Boolean) -> Unit = {},
    onBrightnessChange: (Float) -> Unit = {},
    onColorFilterEnabledChange: (Boolean) -> Unit = {},
    onColorFilterModeChange: (Int) -> Unit = {},
    onRedChange: (Float) -> Unit = {},
    onGreenChange: (Float) -> Unit = {},
    onBlueChange: (Float) -> Unit = {},
    onAlphaChange: (Float) -> Unit = {},
    onGrayscaleChange: (Boolean) -> Unit = {},
    onInvertedChange: (Boolean) -> Unit = {},
    onShowPageNumberChange: (Boolean) -> Unit = {},
    onFullscreenChange: (Boolean) -> Unit = {},
    onKeepScreenOnChange: (Boolean) -> Unit = {},
    onShowFullMenuOnTapChange: (Boolean) -> Unit = {},
    onAlwaysShowChapterTransitionChange: (Boolean) -> Unit = {},
    onFlashEnabledChange: (Boolean) -> Unit = {},
    onFlashDurationChange: (Int) -> Unit = {},
    onFlashIntervalChange: (Int) -> Unit = {},
    onFlashColorChange: (FlashColor) -> Unit = {},
    onCropBordersChange: (Boolean) -> Unit = {},
    onCropBordersWebtoonChange: (Boolean) -> Unit = {},
    onPageTransitionsChange: (Boolean) -> Unit = {},
    onInvertDoublePagesChange: (Boolean) -> Unit = {},
    onNavigationModePagerChange: (Int) -> Unit = {},
    onNavigationModeWebtoonChange: (Int) -> Unit = {},
    onPagerNavInvertedChange: (ViewerNavigation.TappingInvertMode) -> Unit = {},
    onWebtoonNavInvertedChange: (ViewerNavigation.TappingInvertMode) -> Unit = {},
    onReadingModeChange: (Int) -> Unit = {},
    onOrientationChange: (Int) -> Unit = {},
    onBackgroundColorChange: (Int) -> Unit = {},
    onImageScaleTypeChange: (Int) -> Unit = {},
    onZoomStartChange: (Int) -> Unit = {},
    onLandscapeZoomChange: (Boolean) -> Unit = {},
    onNavigateToPanChange: (Boolean) -> Unit = {},
    onPageLayoutChange: (Int) -> Unit = {},
    onPagerCutoutChange: (Int) -> Unit = {},
    onLandscapeCutoutChange: (Int) -> Unit = {},
    onWebtoonSidePaddingChange: (Int) -> Unit = {},
    onWebtoonEnableZoomOutChange: (Boolean) -> Unit = {},
    onWebtoonPageLayoutChange: (Int) -> Unit = {},
) {
    Column(modifier = modifier.fillMaxWidth()) {
        val tabs = ReaderSettingsTab.entries
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PrimaryTabRow(
                selectedTabIndex = tabs.indexOf(selectedTab),
                modifier = Modifier.weight(1f),
            ) {
                tabs.forEach { tab ->
                    Tab(
                        selected = tab == selectedTab,
                        onClick = { onTabSelected(tab) },
                        text = {
                            Text(
                                stringResource(if (tab == ReaderSettingsTab.Paged) pagedTabLabelRes else tab.labelRes),
                                maxLines = 1,
                            )
                        },
                    )
                }
            }
            IconButton(
                onClick = onOpenGlobalSettings,
                modifier = Modifier.padding(end = 4.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = stringResource(R.string.reader_settings),
                )
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                when (selectedTab) {
                    ReaderSettingsTab.General ->
                        GeneralTab(
                            state = state,
                            onShowPageNumberChange = onShowPageNumberChange,
                            onFullscreenChange = onFullscreenChange,
                            onKeepScreenOnChange = onKeepScreenOnChange,
                            onShowFullMenuOnTapChange = onShowFullMenuOnTapChange,
                            onAlwaysShowChapterTransitionChange = onAlwaysShowChapterTransitionChange,
                            onFlashEnabledChange = onFlashEnabledChange,
                            onFlashDurationChange = onFlashDurationChange,
                            onFlashIntervalChange = onFlashIntervalChange,
                            onFlashColorChange = onFlashColorChange,
                            onReadingModeChange = onReadingModeChange,
                            onOrientationChange = onOrientationChange,
                            onBackgroundColorChange = onBackgroundColorChange,
                        )
                    ReaderSettingsTab.Paged ->
                        ViewerTab(
                            state = state,
                            onCropBordersChange = onCropBordersChange,
                            onCropBordersWebtoonChange = onCropBordersWebtoonChange,
                            onPageTransitionsChange = onPageTransitionsChange,
                            onInvertDoublePagesChange = onInvertDoublePagesChange,
                            onNavigationModePagerChange = onNavigationModePagerChange,
                            onNavigationModeWebtoonChange = onNavigationModeWebtoonChange,
                            onPagerNavInvertedChange = onPagerNavInvertedChange,
                            onWebtoonNavInvertedChange = onWebtoonNavInvertedChange,
                            onImageScaleTypeChange = onImageScaleTypeChange,
                            onZoomStartChange = onZoomStartChange,
                            onLandscapeZoomChange = onLandscapeZoomChange,
                            onNavigateToPanChange = onNavigateToPanChange,
                            onPageLayoutChange = onPageLayoutChange,
                            onPagerCutoutChange = onPagerCutoutChange,
                            onLandscapeCutoutChange = onLandscapeCutoutChange,
                            onWebtoonSidePaddingChange = onWebtoonSidePaddingChange,
                            onWebtoonEnableZoomOutChange = onWebtoonEnableZoomOutChange,
                            onWebtoonPageLayoutChange = onWebtoonPageLayoutChange,
                        )
                    ReaderSettingsTab.Filter ->
                        FilterTab(
                            state = state,
                            isPreviewActive = isPreviewActive,
                            onPreviewToggle = onPreviewToggle,
                            onCustomBrightnessEnabledChange = onCustomBrightnessEnabledChange,
                            onBrightnessChange = onBrightnessChange,
                            onColorFilterEnabledChange = onColorFilterEnabledChange,
                            onColorFilterModeChange = onColorFilterModeChange,
                            onRedChange = onRedChange,
                            onGreenChange = onGreenChange,
                            onBlueChange = onBlueChange,
                            onAlphaChange = onAlphaChange,
                            onGrayscaleChange = onGrayscaleChange,
                            onInvertedChange = onInvertedChange,
                        )
                }
            }
        }
    }
}

@Composable
private fun GeneralTab(
    state: ReaderSettingsState,
    onShowPageNumberChange: (Boolean) -> Unit,
    onFullscreenChange: (Boolean) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onShowFullMenuOnTapChange: (Boolean) -> Unit,
    onAlwaysShowChapterTransitionChange: (Boolean) -> Unit,
    onFlashEnabledChange: (Boolean) -> Unit,
    onFlashDurationChange: (Int) -> Unit,
    onFlashIntervalChange: (Int) -> Unit,
    onFlashColorChange: (FlashColor) -> Unit,
    onReadingModeChange: (Int) -> Unit,
    onOrientationChange: (Int) -> Unit,
    onBackgroundColorChange: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ChipGroupRow(
            label = stringResource(R.string.reading_mode),
            options = ReadingModeType.entries.map { ChipOption(it.prefValue, stringResource(it.stringRes)) },
            selectedValue = state.readingMode,
            onSelect = onReadingModeChange,
        )
        ChipGroupRow(
            label = stringResource(R.string.orientation),
            options = OrientationType.entries.map { ChipOption(it.prefValue, stringResource(it.stringRes)) },
            selectedValue = state.orientation,
            onSelect = onOrientationChange,
        )
        ChipGroupRow(
            label = stringResource(R.string.background_color),
            options = ReaderBackgroundColor.entries.map { ChipOption(it.prefValue, stringResource(it.stringRes)) },
            selectedValue = state.backgroundColor,
            onSelect = onBackgroundColorChange,
        )
        SwitchRow(stringResource(R.string.show_page_number), state.showPageNumber, onShowPageNumberChange)
        SwitchRow(stringResource(R.string.fullscreen), state.fullscreen, onFullscreenChange)
        SwitchRow(stringResource(R.string.keep_screen_on), state.keepScreenOn, onKeepScreenOnChange)
        SwitchRow(stringResource(R.string.show_full_menu_on_tap), state.showFullMenuOnTap, onShowFullMenuOnTapChange)
        SwitchRow(
            stringResource(R.string.always_show_chapter_transition),
            state.alwaysShowChapterTransition,
            onAlwaysShowChapterTransitionChange,
        )
        SwitchRow(stringResource(R.string.flash_page_on_change), state.flashEnabled, onFlashEnabledChange)
        if (state.flashEnabled) {
            SliderRow(
                label = stringResource(R.string.flash_duration),
                valueText = "${state.flashDurationMillis}ms",
                value = state.flashDurationMillis.toFloat(),
                valueRange = 100f..1500f,
                steps = 13,
                onValueChange = { onFlashDurationChange(it.roundToInt()) },
            )
            SliderRow(
                label = stringResource(R.string.flash_page_interval),
                valueText =
                    pluralStringResource(
                        R.plurals.pages_plural,
                        state.flashInterval,
                        state.flashInterval,
                    ),
                value = state.flashInterval.toFloat(),
                valueRange = 1f..10f,
                steps = 8,
                onValueChange = { onFlashIntervalChange(it.roundToInt()) },
            )
            ChipGroupRow(
                label = stringResource(R.string.flash_with),
                options =
                    listOf(
                        ChipOption(FlashColor.BLACK.ordinal, stringResource(R.string.flash_black)),
                        ChipOption(FlashColor.WHITE.ordinal, stringResource(R.string.flash_white)),
                        ChipOption(FlashColor.WHITE_BLACK.ordinal, stringResource(R.string.flash_white_then_black)),
                    ),
                selectedValue = state.flashColor.ordinal,
                onSelect = { onFlashColorChange(FlashColor.entries[it]) },
            )
        }
    }
}

@Composable
private fun ViewerTab(
    state: ReaderSettingsState,
    onCropBordersChange: (Boolean) -> Unit,
    onCropBordersWebtoonChange: (Boolean) -> Unit,
    onPageTransitionsChange: (Boolean) -> Unit,
    onInvertDoublePagesChange: (Boolean) -> Unit,
    onNavigationModePagerChange: (Int) -> Unit,
    onNavigationModeWebtoonChange: (Int) -> Unit,
    onPagerNavInvertedChange: (ViewerNavigation.TappingInvertMode) -> Unit,
    onWebtoonNavInvertedChange: (ViewerNavigation.TappingInvertMode) -> Unit,
    onImageScaleTypeChange: (Int) -> Unit,
    onZoomStartChange: (Int) -> Unit,
    onLandscapeZoomChange: (Boolean) -> Unit,
    onNavigateToPanChange: (Boolean) -> Unit,
    onPageLayoutChange: (Int) -> Unit,
    onPagerCutoutChange: (Int) -> Unit,
    onLandscapeCutoutChange: (Int) -> Unit,
    onWebtoonSidePaddingChange: (Int) -> Unit,
    onWebtoonEnableZoomOutChange: (Boolean) -> Unit,
    onWebtoonPageLayoutChange: (Int) -> Unit,
) {
    val navOptions =
        listOf(
            ChipOption(0, stringResource(R.string.default_value)),
            ChipOption(1, stringResource(R.string.l_nav)),
            ChipOption(2, stringResource(R.string.kindlish_nav)),
            ChipOption(3, stringResource(R.string.edge_nav)),
            ChipOption(4, stringResource(R.string.right_and_left_nav)),
            ChipOption(5, stringResource(R.string.disabled)),
        )
    val invertOptions =
        listOf(
            ChipOption(0, stringResource(R.string.none)),
            ChipOption(1, stringResource(R.string.horizontally)),
            ChipOption(2, stringResource(R.string.vertically)),
            ChipOption(3, stringResource(R.string.both_axes)),
        )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (state.isWebtoon) {
            ChipGroupRow(
                label = stringResource(R.string.tap_zones),
                options = navOptions,
                selectedValue = state.navigationModeWebtoon,
                onSelect = onNavigationModeWebtoonChange,
            )
            ChipGroupRow(
                label = stringResource(R.string.invert_tapping),
                options = invertOptions,
                selectedValue = state.webtoonNavInverted.ordinal,
                onSelect = { onWebtoonNavInvertedChange(ViewerNavigation.TappingInvertMode.entries[it]) },
            )
            SwitchRow(stringResource(R.string.crop_borders), state.cropBordersWebtoon, onCropBordersWebtoonChange)
            SliderRow(
                label = stringResource(R.string.pref_webtoon_side_padding),
                valueText =
                    if (state.webtoonSidePadding == 0) {
                        stringResource(R.string.none)
                    } else {
                        "${state.webtoonSidePadding}%"
                    },
                value = state.webtoonSidePadding.toFloat(),
                valueRange = 0f..30f,
                steps = 5,
                onValueChange = { onWebtoonSidePaddingChange(it.roundToInt()) },
            )
            SwitchRow(stringResource(R.string.enable_zoom_out), state.webtoonEnableZoomOut, onWebtoonEnableZoomOutChange)
            ChipGroupRow(
                label = stringResource(R.string.page_layout),
                options =
                    stringArrayResource(R.array.webtoon_page_layouts).mapIndexed { index, label ->
                        ChipOption(index, label)
                    },
                selectedValue = state.webtoonPageLayout,
                onSelect = onWebtoonPageLayoutChange,
            )
            SwitchRow(stringResource(R.string.animate_page_transitions), state.pageTransitions, onPageTransitionsChange)
            if (state.webtoonPageLayout != 0) {
                SwitchRow(stringResource(R.string.invert_double_pages), state.invertDoublePages, onInvertDoublePagesChange)
            }
        } else {
            ChipGroupRow(
                label = stringResource(R.string.tap_zones),
                options = navOptions,
                selectedValue = state.navigationModePager,
                onSelect = onNavigationModePagerChange,
            )
            ChipGroupRow(
                label = stringResource(R.string.invert_tapping),
                options = invertOptions,
                selectedValue = state.pagerNavInverted.ordinal,
                onSelect = { onPagerNavInvertedChange(ViewerNavigation.TappingInvertMode.entries[it]) },
            )
            ChipGroupRow(
                label = stringResource(R.string.scale_type),
                options =
                    stringArrayResource(R.array.image_scale_type).mapIndexed { index, label ->
                        ChipOption(index + 1, label)
                    },
                selectedValue = state.imageScaleType,
                onSelect = onImageScaleTypeChange,
            )
            if (state.imageScaleType == 1) {
                SwitchRow(stringResource(R.string.zoom_double_page_spreads), state.landscapeZoom, onLandscapeZoomChange)
            }
            SwitchRow(stringResource(R.string.navigate_pan), state.navigateToPan, onNavigateToPanChange)
            ChipGroupRow(
                label = stringResource(R.string.page_layout),
                options = PageLayout.entries.map { ChipOption(it.value, stringResource(it.stringRes)) },
                selectedValue = state.pageLayout,
                onSelect = onPageLayoutChange,
            )
            ChipGroupRow(
                label = "${stringResource(R.string.cutout_area_behavior)} (${stringResource(R.string.portrait)})",
                options =
                    stringArrayResource(R.array.cutout_behavior).mapIndexed { index, label ->
                        ChipOption(index, label)
                    },
                selectedValue = state.pagerCutoutBehavior,
                onSelect = onPagerCutoutChange,
            )
            ChipGroupRow(
                label = "${stringResource(R.string.cutout_area_behavior)} (${stringResource(R.string.landscape)})",
                options =
                    stringArrayResource(R.array.cutout_behavior_landscape).mapIndexed { index, label ->
                        ChipOption(index, label)
                    },
                selectedValue = state.landscapeCutoutBehavior,
                onSelect = onLandscapeCutoutChange,
            )
            ChipGroupRow(
                label = stringResource(R.string.zoom_start_position),
                options =
                    stringArrayResource(R.array.zoom_start).mapIndexed { index, label ->
                        ChipOption(index + 1, label)
                    },
                selectedValue = state.zoomStart,
                onSelect = onZoomStartChange,
            )
            SwitchRow(stringResource(R.string.crop_borders), state.cropBorders, onCropBordersChange)
            SwitchRow(stringResource(R.string.animate_page_transitions), state.pageTransitions, onPageTransitionsChange)
            if (state.pageLayout != PageLayout.SINGLE_PAGE.value) {
                SwitchRow(stringResource(R.string.invert_double_pages), state.invertDoublePages, onInvertDoublePagesChange)
            }
        }
    }
}

@Composable
private fun FilterTab(
    state: ReaderSettingsState,
    isPreviewActive: Boolean,
    onPreviewToggle: () -> Unit,
    onCustomBrightnessEnabledChange: (Boolean) -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onColorFilterEnabledChange: (Boolean) -> Unit,
    onColorFilterModeChange: (Int) -> Unit,
    onRedChange: (Float) -> Unit,
    onGreenChange: (Float) -> Unit,
    onBlueChange: (Float) -> Unit,
    onAlphaChange: (Float) -> Unit,
    onGrayscaleChange: (Boolean) -> Unit,
    onInvertedChange: (Boolean) -> Unit,
) {
    val rgbEnabled = state.colorFilterEnabled && state.alpha > 0f
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            FilterChip(
                selected = isPreviewActive,
                onClick = onPreviewToggle,
                label = { Text(stringResource(R.string.preview), maxLines = 1) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Visibility,
                        contentDescription = null,
                    )
                },
            )
            Text(
                text = stringResource(R.string.use_custom_color_filter),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = state.colorFilterEnabled, onCheckedChange = onColorFilterEnabledChange)
        }
        SliderRow(
            label = stringResource(R.string.red_initial),
            valueText = (state.red * 255f).roundToInt().toString(),
            value = state.red,
            valueRange = 0f..1f,
            enabled = rgbEnabled,
            onValueChange = onRedChange,
        )
        SliderRow(
            label = stringResource(R.string.green_initial),
            valueText = (state.green * 255f).roundToInt().toString(),
            value = state.green,
            valueRange = 0f..1f,
            enabled = rgbEnabled,
            onValueChange = onGreenChange,
        )
        SliderRow(
            label = stringResource(R.string.blue_initial),
            valueText = (state.blue * 255f).roundToInt().toString(),
            value = state.blue,
            valueRange = 0f..1f,
            enabled = rgbEnabled,
            onValueChange = onBlueChange,
        )
        SliderRow(
            label = stringResource(R.string.alpha_initial),
            valueText = (state.alpha * 255f).roundToInt().toString(),
            value = state.alpha,
            valueRange = 0f..1f,
            enabled = state.colorFilterEnabled,
            onValueChange = onAlphaChange,
        )
        ChipGroupRow(
            label = stringResource(R.string.color_filter_blend_mode),
            options =
                ReaderColorFilterMode.availableEntries().map {
                    ChipOption(it.prefValue, stringResource(it.labelRes))
                },
            selectedValue = state.colorFilterMode,
            onSelect = onColorFilterModeChange,
            enabled = state.colorFilterEnabled,
        )
        SwitchRow(
            stringResource(R.string.use_custom_brightness),
            state.customBrightnessEnabled,
            onCustomBrightnessEnabledChange,
        )
        SliderRow(
            label = "Brightness",
            valueText = state.brightness.roundToInt().toString(),
            value = state.brightness.coerceIn(ReaderSettingsState.BRIGHTNESS_MIN, ReaderSettingsState.BRIGHTNESS_MAX),
            valueRange = ReaderSettingsState.BRIGHTNESS_MIN..ReaderSettingsState.BRIGHTNESS_MAX,
            steps = 174,
            enabled = state.customBrightnessEnabled,
            onValueChange = onBrightnessChange,
        )
        SwitchRow(stringResource(R.string.grayscale), state.grayscale, onGrayscaleChange)
        SwitchRow(stringResource(R.string.pref_inverted_colors), state.inverted, onInvertedChange)
    }
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    steps: Int = 0,
    enabled: Boolean = true,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = value.coerceIn(valueRange),
            onValueChange = { onValueChange(it) },
            enabled = enabled,
            valueRange = valueRange,
            steps = steps,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private data class ChipOption(
    val value: Int,
    val label: String,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChipGroupRow(
    label: String,
    options: List<ChipOption>,
    selectedValue: Int,
    onSelect: (Int) -> Unit,
    enabled: Boolean = true,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            options.forEach { option ->
                FilterChip(
                    selected = option.value == selectedValue,
                    onClick = { onSelect(option.value) },
                    enabled = enabled,
                    label = { Text(option.label, maxLines = 1) },
                )
            }
        }
    }
}

@Composable
fun ReaderFilterCompactPreviewBar(
    state: ReaderSettingsState,
    onExitCompactPreview: () -> Unit,
    onCustomBrightnessEnabledChange: (Boolean) -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onColorFilterEnabledChange: (Boolean) -> Unit,
    onRedChange: (Float) -> Unit,
    onGreenChange: (Float) -> Unit,
    onBlueChange: (Float) -> Unit,
    onAlphaChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rgbEnabled = state.colorFilterEnabled && state.alpha > 0f
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = true,
                onClick = onExitCompactPreview,
                label = { Text(stringResource(R.string.preview), maxLines = 1) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Visibility,
                        contentDescription = null,
                    )
                },
            )
            Text(
                text = stringResource(R.string.filter),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = state.colorFilterEnabled, onCheckedChange = onColorFilterEnabledChange)
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item {
                SliderRow(
                    label = stringResource(R.string.alpha_initial),
                    valueText = (state.alpha * 255f).roundToInt().toString(),
                    value = state.alpha,
                    valueRange = 0f..1f,
                    enabled = state.colorFilterEnabled,
                    onValueChange = onAlphaChange,
                )
            }
            item {
                SliderRow(
                    label = stringResource(R.string.red_initial),
                    valueText = (state.red * 255f).roundToInt().toString(),
                    value = state.red,
                    valueRange = 0f..1f,
                    enabled = rgbEnabled,
                    onValueChange = onRedChange,
                )
            }
            item {
                SliderRow(
                    label = stringResource(R.string.green_initial),
                    valueText = (state.green * 255f).roundToInt().toString(),
                    value = state.green,
                    valueRange = 0f..1f,
                    enabled = rgbEnabled,
                    onValueChange = onGreenChange,
                )
            }
            item {
                SliderRow(
                    label = stringResource(R.string.blue_initial),
                    valueText = (state.blue * 255f).roundToInt().toString(),
                    value = state.blue,
                    valueRange = 0f..1f,
                    enabled = rgbEnabled,
                    onValueChange = onBlueChange,
                )
            }
            item {
                SwitchRow(
                    stringResource(R.string.use_custom_brightness),
                    state.customBrightnessEnabled,
                    onCustomBrightnessEnabledChange,
                )
            }
            item {
                SliderRow(
                    label = "Brightness",
                    valueText = state.brightness.roundToInt().toString(),
                    value = state.brightness.coerceIn(ReaderSettingsState.BRIGHTNESS_MIN, ReaderSettingsState.BRIGHTNESS_MAX),
                    valueRange = ReaderSettingsState.BRIGHTNESS_MIN..ReaderSettingsState.BRIGHTNESS_MAX,
                    steps = 174,
                    enabled = state.customBrightnessEnabled,
                    onValueChange = onBrightnessChange,
                )
            }
        }
    }
}

@Preview(name = "Reader settings sheet", showBackground = true)
@Composable
private fun ReaderSettingsSheetPreview() {
    var tab by remember { mutableStateOf(ReaderSettingsTab.Filter) }
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            ReaderSettingsSheetContent(
                state =
                    ReaderSettingsState(
                        brightness = -30f,
                        customBrightnessEnabled = true,
                        colorFilterEnabled = true,
                        alpha = 0.4f,
                    ),
                selectedTab = tab,
                onTabSelected = { tab = it },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Preview(name = "Reader settings sheet (Night)", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ReaderSettingsSheetNightPreview() {
    var tab by remember { mutableStateOf(ReaderSettingsTab.General) }
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            ReaderSettingsSheetContent(
                state = ReaderSettingsState(flashEnabled = true),
                selectedTab = tab,
                onTabSelected = { tab = it },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
