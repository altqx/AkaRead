package app.akaread.presentation.reader

import android.content.res.Configuration
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.presentation.core.components.ExpressiveSegmentedTabRow
import app.akaread.presentation.core.components.ExpressiveTabItem
import app.akaread.presentation.core.components.SheetCardDivider
import app.akaread.presentation.core.components.SheetCardGroup
import app.akaread.presentation.core.components.SheetSectionLabel
import app.akaread.presentation.core.components.SheetSwitchRow
import app.akaread.ui.reader.AutoScrollSpeed
import app.akaread.ui.reader.settings.FlashColor
import app.akaread.ui.reader.settings.OrientationType
import app.akaread.ui.reader.settings.PageLayout
import app.akaread.ui.reader.settings.ReaderBackgroundColor
import app.akaread.ui.reader.settings.ReadingModeType
import app.akaread.ui.reader.viewer.ViewerNavigation
import app.akaread.util.compose.AppComposeTheme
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
    val autoScrollSpeed: Float = AutoScrollSpeed.DEFAULT_SPEED,
    val showAutoScrollControls: Boolean = true,
    val flashEnabled: Boolean = false,
    val flashDurationMillis: Int = 100,
    val flashInterval: Int = 1,
    val flashColor: FlashColor = FlashColor.BLACK,
    val backgroundMusicEnabled: Boolean = true,
    val backgroundMusicVolume: Int = 80,
    val cropBorders: Boolean = false,
    val cropBordersWebtoon: Boolean = false,
    val pageTransitions: Boolean = true,
    val invertDoublePages: Boolean = false,
    val dualPageRotateToFit: Boolean = false,
    val dualPageRotateToFitInvert: Boolean = false,
    val webtoonInvertDoublePages: Boolean = false,
    val dualPageRotateToFitWebtoon: Boolean = false,
    val dualPageRotateToFitInvertWebtoon: Boolean = false,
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
    val webtoonDoubleTapZoomEnabled: Boolean = true,
    val webtoonEnableZoomOut: Boolean = false,
    val webtoonPageLayout: Int = 0,
    val ambientEdgeBackground: Boolean = false,
    val magnifyingLoupeEnabled: Boolean = false,
    val magnifyingLoupeZoom: Float = 2.5f,
    val bookFoldShadowEnabled: Boolean = false,
    val bookFoldShadowIntensity: Int = 55,
    val doublePageSpreadGapDp: Int = 0,
    val virtualBlankPageAtStart: Boolean = false,
    val readerMicroStatusBar: Boolean = false,
    val readerMicroStatusBatteryThreshold: Int = 25,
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
    onOpenGlobalSettings: (() -> Unit)? = {},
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
    onAutoScrollSpeedChange: (Float) -> Unit = {},
    onShowAutoScrollControlsChange: (Boolean) -> Unit = {},
    onFlashEnabledChange: (Boolean) -> Unit = {},
    onFlashDurationChange: (Int) -> Unit = {},
    onFlashIntervalChange: (Int) -> Unit = {},
    onFlashColorChange: (FlashColor) -> Unit = {},
    onBackgroundMusicEnabledChange: (Boolean) -> Unit = {},
    onBackgroundMusicVolumeChange: (Int) -> Unit = {},
    onCropBordersChange: (Boolean) -> Unit = {},
    onCropBordersWebtoonChange: (Boolean) -> Unit = {},
    onPageTransitionsChange: (Boolean) -> Unit = {},
    onInvertDoublePagesChange: (Boolean) -> Unit = {},
    onDualPageRotateToFitChange: (Boolean) -> Unit = {},
    onDualPageRotateToFitInvertChange: (Boolean) -> Unit = {},
    onWebtoonInvertDoublePagesChange: (Boolean) -> Unit = {},
    onDualPageRotateToFitWebtoonChange: (Boolean) -> Unit = {},
    onDualPageRotateToFitInvertWebtoonChange: (Boolean) -> Unit = {},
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
    onWebtoonDoubleTapZoomEnabledChange: (Boolean) -> Unit = {},
    onWebtoonEnableZoomOutChange: (Boolean) -> Unit = {},
    onWebtoonPageLayoutChange: (Int) -> Unit = {},
    onAmbientEdgeBackgroundChange: (Boolean) -> Unit = {},
    onMagnifyingLoupeEnabledChange: (Boolean) -> Unit = {},
    onMagnifyingLoupeZoomChange: (Float) -> Unit = {},
    onBookFoldShadowEnabledChange: (Boolean) -> Unit = {},
    onBookFoldShadowIntensityChange: (Int) -> Unit = {},
    onDoublePageSpreadGapDpChange: (Int) -> Unit = {},
    onVirtualBlankPageAtStartChange: (Boolean) -> Unit = {},
    onReaderMicroStatusBarChange: (Boolean) -> Unit = {},
    onReaderMicroStatusBatteryThresholdChange: (Int) -> Unit = {},
) {
    Column(modifier = modifier.fillMaxWidth()) {
        val tabs = ReaderSettingsTab.entries
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ExpressiveSegmentedTabRow(
                tabs =
                    tabs.map { tab ->
                        ExpressiveTabItem(
                            label =
                                stringResource(
                                    if (tab == ReaderSettingsTab.Paged) pagedTabLabelRes else tab.labelRes,
                                ),
                        )
                    },
                selectedIndex = tabs.indexOf(selectedTab),
                onTabSelected = { index -> onTabSelected(tabs[index]) },
                modifier = Modifier.weight(1f),
            )
            if (onOpenGlobalSettings != null) {
                FilledTonalIconButton(
                    onClick = onOpenGlobalSettings,
                    modifier = Modifier.size(44.dp),
                    shape = CircleShape,
                    colors =
                        IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = stringResource(R.string.reader_settings),
                    )
                }
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                    label = "readerSettingsTab",
                ) { tab ->
                    when (tab) {
                        ReaderSettingsTab.General ->
                            GeneralTab(
                                state = state,
                                onShowPageNumberChange = onShowPageNumberChange,
                                onFullscreenChange = onFullscreenChange,
                                onKeepScreenOnChange = onKeepScreenOnChange,
                                onShowFullMenuOnTapChange = onShowFullMenuOnTapChange,
                                onAlwaysShowChapterTransitionChange = onAlwaysShowChapterTransitionChange,
                                onAutoScrollSpeedChange = onAutoScrollSpeedChange,
                                onShowAutoScrollControlsChange = onShowAutoScrollControlsChange,
                                onFlashEnabledChange = onFlashEnabledChange,
                                onFlashDurationChange = onFlashDurationChange,
                                onFlashIntervalChange = onFlashIntervalChange,
                                onFlashColorChange = onFlashColorChange,
                                onBackgroundMusicEnabledChange = onBackgroundMusicEnabledChange,
                                onBackgroundMusicVolumeChange = onBackgroundMusicVolumeChange,
                                onReadingModeChange = onReadingModeChange,
                                onOrientationChange = onOrientationChange,
                                onBackgroundColorChange = onBackgroundColorChange,
                                onAmbientEdgeBackgroundChange = onAmbientEdgeBackgroundChange,
                                onMagnifyingLoupeEnabledChange = onMagnifyingLoupeEnabledChange,
                                onMagnifyingLoupeZoomChange = onMagnifyingLoupeZoomChange,
                                onReaderMicroStatusBarChange = onReaderMicroStatusBarChange,
                                onReaderMicroStatusBatteryThresholdChange = onReaderMicroStatusBatteryThresholdChange,
                            )
                        ReaderSettingsTab.Paged ->
                            ViewerTab(
                                state = state,
                                onCropBordersChange = onCropBordersChange,
                                onCropBordersWebtoonChange = onCropBordersWebtoonChange,
                                onPageTransitionsChange = onPageTransitionsChange,
                                onInvertDoublePagesChange = onInvertDoublePagesChange,
                                onDualPageRotateToFitChange = onDualPageRotateToFitChange,
                                onDualPageRotateToFitInvertChange = onDualPageRotateToFitInvertChange,
                                onWebtoonInvertDoublePagesChange = onWebtoonInvertDoublePagesChange,
                                onDualPageRotateToFitWebtoonChange = onDualPageRotateToFitWebtoonChange,
                                onDualPageRotateToFitInvertWebtoonChange = onDualPageRotateToFitInvertWebtoonChange,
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
                                onWebtoonDoubleTapZoomEnabledChange = onWebtoonDoubleTapZoomEnabledChange,
                                onWebtoonEnableZoomOutChange = onWebtoonEnableZoomOutChange,
                                onWebtoonPageLayoutChange = onWebtoonPageLayoutChange,
                                onBookFoldShadowEnabledChange = onBookFoldShadowEnabledChange,
                                onBookFoldShadowIntensityChange = onBookFoldShadowIntensityChange,
                                onDoublePageSpreadGapDpChange = onDoublePageSpreadGapDpChange,
                                onVirtualBlankPageAtStartChange = onVirtualBlankPageAtStartChange,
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
}

@Composable
private fun GeneralTab(
    state: ReaderSettingsState,
    onShowPageNumberChange: (Boolean) -> Unit,
    onFullscreenChange: (Boolean) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onShowFullMenuOnTapChange: (Boolean) -> Unit,
    onAlwaysShowChapterTransitionChange: (Boolean) -> Unit,
    onAutoScrollSpeedChange: (Float) -> Unit,
    onShowAutoScrollControlsChange: (Boolean) -> Unit,
    onFlashEnabledChange: (Boolean) -> Unit,
    onFlashDurationChange: (Int) -> Unit,
    onFlashIntervalChange: (Int) -> Unit,
    onFlashColorChange: (FlashColor) -> Unit,
    onBackgroundMusicEnabledChange: (Boolean) -> Unit,
    onBackgroundMusicVolumeChange: (Int) -> Unit,
    onReadingModeChange: (Int) -> Unit,
    onOrientationChange: (Int) -> Unit,
    onBackgroundColorChange: (Int) -> Unit,
    onAmbientEdgeBackgroundChange: (Boolean) -> Unit,
    onMagnifyingLoupeEnabledChange: (Boolean) -> Unit,
    onMagnifyingLoupeZoomChange: (Float) -> Unit,
    onReaderMicroStatusBarChange: (Boolean) -> Unit,
    onReaderMicroStatusBatteryThresholdChange: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SheetSectionLabel(text = stringResource(R.string.display))
        SheetCardGroup {
            ChipGroupRow(
                label = stringResource(R.string.reading_mode),
                options = ReadingModeType.entries.map { ChipOption(it.prefValue, stringResource(it.stringRes)) },
                selectedValue = state.readingMode,
                onSelect = onReadingModeChange,
            )
            SheetCardDivider()
            ChipGroupRow(
                label = stringResource(R.string.orientation),
                options = OrientationType.entries.map { ChipOption(it.prefValue, stringResource(it.stringRes)) },
                selectedValue = state.orientation,
                onSelect = onOrientationChange,
            )
            SheetCardDivider()
            ChipGroupRow(
                label = stringResource(R.string.background_color),
                options = ReaderBackgroundColor.entries.map { ChipOption(it.prefValue, stringResource(it.stringRes)) },
                selectedValue = state.backgroundColor,
                onSelect = onBackgroundColorChange,
            )
        }
        SheetCardGroup {
            SheetSwitchRow(stringResource(R.string.show_page_number), state.showPageNumber, onShowPageNumberChange)
            SheetCardDivider()
            SheetSwitchRow(stringResource(R.string.fullscreen), state.fullscreen, onFullscreenChange)
            SheetCardDivider()
            SheetSwitchRow(stringResource(R.string.keep_screen_on), state.keepScreenOn, onKeepScreenOnChange)
            SheetCardDivider()
            SheetSwitchRow(stringResource(R.string.show_full_menu_on_tap), state.showFullMenuOnTap, onShowFullMenuOnTapChange)
            SheetCardDivider()
            SheetSwitchRow(
                stringResource(R.string.always_show_chapter_transition),
                state.alwaysShowChapterTransition,
                onAlwaysShowChapterTransitionChange,
            )
            SheetCardDivider()
            SheetSwitchRow(
                stringResource(R.string.ambient_edge_background_long),
                state.ambientEdgeBackground,
                onAmbientEdgeBackgroundChange,
            )
            SheetCardDivider()
            SheetSwitchRow(
                stringResource(R.string.magnifying_loupe),
                state.magnifyingLoupeEnabled,
                onMagnifyingLoupeEnabledChange,
            )
            AnimatedVisibility(
                visible = state.magnifyingLoupeEnabled,
                enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SheetCardDivider()
                    val clampedZoom = state.magnifyingLoupeZoom.coerceIn(2f, 3f)
                    SliderRow(
                        label = stringResource(R.string.magnifying_loupe_zoom),
                        valueText = String.format(java.util.Locale.US, "%.1fx", clampedZoom),
                        value = clampedZoom,
                        valueRange = 2f..3f,
                        steps = 9,
                        onValueChange = { onMagnifyingLoupeZoomChange((it * 10f).roundToInt() / 10f) },
                    )
                }
            }
            SheetCardDivider()
            SheetSwitchRow(
                stringResource(R.string.reader_micro_status_bar),
                state.readerMicroStatusBar,
                onReaderMicroStatusBarChange,
            )
            AnimatedVisibility(
                visible = state.readerMicroStatusBar,
                enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SheetCardDivider()
                    SliderRow(
                        label = stringResource(R.string.reader_micro_status_battery_threshold),
                        valueText = "${state.readerMicroStatusBatteryThreshold}%",
                        value = state.readerMicroStatusBatteryThreshold.toFloat(),
                        valueRange = 5f..100f,
                        steps = 18,
                        onValueChange = { onReaderMicroStatusBatteryThresholdChange(((it / 5f).roundToInt() * 5).coerceIn(5, 100)) },
                    )
                }
            }
        }
        SheetSectionLabel(text = stringResource(R.string.auto_scroll))
        SheetCardGroup {
            SheetSwitchRow(
                stringResource(R.string.show_auto_scroll_controls),
                state.showAutoScrollControls,
                onShowAutoScrollControlsChange,
            )
            SheetCardDivider()
            val clampedSpeed = AutoScrollSpeed.clamp(state.autoScrollSpeed)
            val speedText =
                if (state.isWebtoon) {
                    AutoScrollSpeed.formatSpeed(clampedSpeed)
                } else {
                    val seconds = AutoScrollSpeed.pagedIntervalMs(clampedSpeed) / 1000f
                    String.format(java.util.Locale.US, "%.1fx (%.1fs)", clampedSpeed, seconds)
                }
            SliderRow(
                label = stringResource(R.string.auto_scroll_speed),
                valueText = speedText,
                value = clampedSpeed,
                valueRange = AutoScrollSpeed.SPEED_RANGE,
                steps = AutoScrollSpeed.SLIDER_STEPS,
                onValueChange = { onAutoScrollSpeedChange(AutoScrollSpeed.snapToStep(it)) },
            )
        }
        SheetSectionLabel(text = stringResource(R.string.e_ink))
        SheetCardGroup {
            SheetSwitchRow(stringResource(R.string.flash_page_on_change), state.flashEnabled, onFlashEnabledChange)
            AnimatedVisibility(
                visible = state.flashEnabled,
                enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SheetCardDivider()
                    SliderRow(
                        label = stringResource(R.string.flash_duration),
                        valueText = "${state.flashDurationMillis}ms",
                        value = state.flashDurationMillis.toFloat(),
                        valueRange = 100f..1500f,
                        steps = 13,
                        onValueChange = { onFlashDurationChange(it.roundToInt()) },
                    )
                    SheetCardDivider()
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
                    SheetCardDivider()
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
        SheetSectionLabel(text = stringResource(R.string.background_music))
        SheetCardGroup {
            SheetSwitchRow(
                stringResource(R.string.background_music),
                state.backgroundMusicEnabled,
                onBackgroundMusicEnabledChange,
            )
            AnimatedVisibility(
                visible = state.backgroundMusicEnabled,
                enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SheetCardDivider()
                    SliderRow(
                        label = stringResource(R.string.background_music_volume),
                        valueText = "${state.backgroundMusicVolume}%",
                        value = state.backgroundMusicVolume.toFloat(),
                        valueRange = 0f..100f,
                        steps = 19,
                        onValueChange = { onBackgroundMusicVolumeChange(((it / 5f).roundToInt() * 5).coerceIn(0, 100)) },
                    )
                }
            }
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
    onDualPageRotateToFitChange: (Boolean) -> Unit,
    onDualPageRotateToFitInvertChange: (Boolean) -> Unit,
    onWebtoonInvertDoublePagesChange: (Boolean) -> Unit,
    onDualPageRotateToFitWebtoonChange: (Boolean) -> Unit,
    onDualPageRotateToFitInvertWebtoonChange: (Boolean) -> Unit,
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
    onWebtoonDoubleTapZoomEnabledChange: (Boolean) -> Unit,
    onWebtoonEnableZoomOutChange: (Boolean) -> Unit,
    onWebtoonPageLayoutChange: (Int) -> Unit,
    onBookFoldShadowEnabledChange: (Boolean) -> Unit,
    onBookFoldShadowIntensityChange: (Int) -> Unit,
    onDoublePageSpreadGapDpChange: (Int) -> Unit,
    onVirtualBlankPageAtStartChange: (Boolean) -> Unit,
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
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (state.isWebtoon) {
            SheetSectionLabel(text = stringResource(R.string.navigation))
            SheetCardGroup {
                ChipGroupRow(
                    label = stringResource(R.string.tap_zones),
                    options = navOptions,
                    selectedValue = state.navigationModeWebtoon,
                    onSelect = onNavigationModeWebtoonChange,
                )
                SheetCardDivider()
                ChipGroupRow(
                    label = stringResource(R.string.invert_tapping),
                    options = invertOptions,
                    selectedValue = state.webtoonNavInverted.ordinal,
                    onSelect = { onWebtoonNavInvertedChange(ViewerNavigation.TappingInvertMode.entries[it]) },
                )
            }
            SheetSectionLabel(text = stringResource(R.string.page_layout))
            SheetCardGroup {
                ChipGroupRow(
                    label = stringResource(R.string.page_layout),
                    options =
                        stringArrayResource(R.array.webtoon_page_layouts).mapIndexed { index, label ->
                            ChipOption(index, label)
                        },
                    selectedValue = state.webtoonPageLayout,
                    onSelect = onWebtoonPageLayoutChange,
                )
                SheetCardDivider()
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
            }
            SheetCardGroup {
                SheetSwitchRow(stringResource(R.string.crop_borders), state.cropBordersWebtoon, onCropBordersWebtoonChange)
                SheetCardDivider()
                SheetSwitchRow(
                    stringResource(R.string.pref_double_tap_zoom),
                    state.webtoonDoubleTapZoomEnabled,
                    onWebtoonDoubleTapZoomEnabledChange,
                )
                SheetCardDivider()
                SheetSwitchRow(stringResource(R.string.enable_zoom_out), state.webtoonEnableZoomOut, onWebtoonEnableZoomOutChange)
                SheetCardDivider()
                SheetSwitchRow(stringResource(R.string.animate_page_transitions), state.pageTransitions, onPageTransitionsChange)
                AnimatedVisibility(
                    visible = state.webtoonPageLayout != PageLayout.SINGLE_PAGE.webtoonValue,
                    enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                    exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SheetCardDivider()
                        SheetSwitchRow(
                            stringResource(R.string.invert_double_pages),
                            state.webtoonInvertDoublePages,
                            onWebtoonInvertDoublePagesChange,
                        )
                    }
                }
                SheetCardDivider()
                SheetSwitchRow(
                    stringResource(R.string.pref_page_rotate),
                    state.dualPageRotateToFitWebtoon,
                    onDualPageRotateToFitWebtoonChange,
                )
                AnimatedVisibility(
                    visible = state.dualPageRotateToFitWebtoon,
                    enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                    exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SheetCardDivider()
                        SheetSwitchRow(
                            stringResource(R.string.pref_page_rotate_invert),
                            state.dualPageRotateToFitInvertWebtoon,
                            onDualPageRotateToFitInvertWebtoonChange,
                        )
                    }
                }
            }
        } else {
            SheetSectionLabel(text = stringResource(R.string.navigation))
            SheetCardGroup {
                ChipGroupRow(
                    label = stringResource(R.string.tap_zones),
                    options = navOptions,
                    selectedValue = state.navigationModePager,
                    onSelect = onNavigationModePagerChange,
                )
                SheetCardDivider()
                ChipGroupRow(
                    label = stringResource(R.string.invert_tapping),
                    options = invertOptions,
                    selectedValue = state.pagerNavInverted.ordinal,
                    onSelect = { onPagerNavInvertedChange(ViewerNavigation.TappingInvertMode.entries[it]) },
                )
                SheetCardDivider()
                SheetSwitchRow(stringResource(R.string.navigate_pan), state.navigateToPan, onNavigateToPanChange)
            }
            SheetSectionLabel(text = stringResource(R.string.page_layout))
            SheetCardGroup {
                ChipGroupRow(
                    label = stringResource(R.string.scale_type),
                    options =
                        stringArrayResource(R.array.image_scale_type).mapIndexed { index, label ->
                            ChipOption(index + 1, label)
                        },
                    selectedValue = state.imageScaleType,
                    onSelect = onImageScaleTypeChange,
                )
                SheetCardDivider()
                ChipGroupRow(
                    label = stringResource(R.string.zoom_start_position),
                    options =
                        stringArrayResource(R.array.zoom_start).mapIndexed { index, label ->
                            ChipOption(index + 1, label)
                        },
                    selectedValue = state.zoomStart,
                    onSelect = onZoomStartChange,
                )
                SheetCardDivider()
                ChipGroupRow(
                    label = stringResource(R.string.page_layout),
                    options = PageLayout.entries.map { ChipOption(it.value, stringResource(it.stringRes)) },
                    selectedValue = state.pageLayout,
                    onSelect = onPageLayoutChange,
                )
                SheetCardDivider()
                ChipGroupRow(
                    label = "${stringResource(R.string.cutout_area_behavior)} (${stringResource(R.string.portrait)})",
                    options =
                        stringArrayResource(R.array.cutout_behavior).mapIndexed { index, label ->
                            ChipOption(index, label)
                        },
                    selectedValue = state.pagerCutoutBehavior,
                    onSelect = onPagerCutoutChange,
                )
                SheetCardDivider()
                ChipGroupRow(
                    label = "${stringResource(R.string.cutout_area_behavior)} (${stringResource(R.string.landscape)})",
                    options =
                        stringArrayResource(R.array.cutout_behavior_landscape).mapIndexed { index, label ->
                            ChipOption(index, label)
                        },
                    selectedValue = state.landscapeCutoutBehavior,
                    onSelect = onLandscapeCutoutChange,
                )
            }
            SheetCardGroup {
                AnimatedVisibility(
                    visible = state.imageScaleType == 1,
                    enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                    exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SheetSwitchRow(stringResource(R.string.zoom_double_page_spreads), state.landscapeZoom, onLandscapeZoomChange)
                        SheetCardDivider()
                    }
                }
                SheetSwitchRow(stringResource(R.string.crop_borders), state.cropBorders, onCropBordersChange)
                SheetCardDivider()
                SheetSwitchRow(stringResource(R.string.animate_page_transitions), state.pageTransitions, onPageTransitionsChange)
                AnimatedVisibility(
                    visible = state.pageLayout != PageLayout.SINGLE_PAGE.value,
                    enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                    exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SheetCardDivider()
                        SheetSwitchRow(stringResource(R.string.invert_double_pages), state.invertDoublePages, onInvertDoublePagesChange)
                        SheetCardDivider()
                        SheetSwitchRow(
                            stringResource(R.string.virtual_blank_page_at_start),
                            state.virtualBlankPageAtStart,
                            onVirtualBlankPageAtStartChange,
                        )
                        SheetCardDivider()
                        SheetSwitchRow(
                            stringResource(R.string.book_fold_shadow),
                            state.bookFoldShadowEnabled,
                            onBookFoldShadowEnabledChange,
                        )
                        AnimatedVisibility(
                            visible = state.bookFoldShadowEnabled,
                            enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                            exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                SheetCardDivider()
                                SliderRow(
                                    label = stringResource(R.string.book_fold_shadow_intensity),
                                    valueText = "${state.bookFoldShadowIntensity}%",
                                    value = state.bookFoldShadowIntensity.toFloat(),
                                    valueRange = 10f..100f,
                                    steps = 8,
                                    onValueChange = { onBookFoldShadowIntensityChange(((it / 10f).roundToInt() * 10).coerceIn(10, 100)) },
                                )
                            }
                        }
                        SheetCardDivider()
                        SliderRow(
                            label = stringResource(R.string.double_page_spread_gap),
                            valueText = if (state.doublePageSpreadGapDp == 0) stringResource(R.string.none) else "${state.doublePageSpreadGapDp}dp",
                            value = state.doublePageSpreadGapDp.toFloat(),
                            valueRange = 0f..24f,
                            steps = 11,
                            onValueChange = { onDoublePageSpreadGapDpChange(((it / 2f).roundToInt() * 2).coerceIn(0, 24)) },
                        )
                    }
                }
                SheetCardDivider()
                SheetSwitchRow(stringResource(R.string.pref_page_rotate), state.dualPageRotateToFit, onDualPageRotateToFitChange)
                AnimatedVisibility(
                    visible = state.dualPageRotateToFit,
                    enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                    exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SheetCardDivider()
                        SheetSwitchRow(
                            stringResource(R.string.pref_page_rotate_invert),
                            state.dualPageRotateToFitInvert,
                            onDualPageRotateToFitInvertChange,
                        )
                    }
                }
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
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(end = 16.dp),
        ) {
            SheetSectionLabel(
                text = stringResource(R.string.filter),
                modifier = Modifier.weight(1f),
            )
            FilterChip(
                selected = isPreviewActive,
                onClick = onPreviewToggle,
                shape = RoundedCornerShape(12.dp),
                colors =
                    FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                label = { Text(stringResource(R.string.preview), maxLines = 1) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Visibility,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
        }
        SheetCardGroup {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = state.colorFilterEnabled,
                            role = Role.Switch,
                            onValueChange = onColorFilterEnabledChange,
                        ).padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(
                    text = stringResource(R.string.use_custom_color_filter),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                )
                ColorFilterSwatch(
                    red = state.red,
                    green = state.green,
                    blue = state.blue,
                    alpha = state.alpha,
                    enabled = state.colorFilterEnabled,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Switch(checked = state.colorFilterEnabled, onCheckedChange = null)
            }
            SheetCardDivider()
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
            SheetCardDivider()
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
        }
        SheetSectionLabel(text = stringResource(R.string.display))
        SheetCardGroup {
            SheetSwitchRow(
                stringResource(R.string.use_custom_brightness),
                state.customBrightnessEnabled,
                onCustomBrightnessEnabledChange,
            )
            SheetCardDivider()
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
        SheetCardGroup {
            SheetSwitchRow(stringResource(R.string.grayscale), state.grayscale, onGrayscaleChange)
            SheetCardDivider()
            SheetSwitchRow(stringResource(R.string.pref_inverted_colors), state.inverted, onInvertedChange)
        }
    }
}

@Composable
private fun ColorFilterSwatch(
    red: Float,
    green: Float,
    blue: Float,
    alpha: Float,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val swatchAlpha = if (enabled) alpha.coerceIn(0f, 1f) else alpha.coerceIn(0f, 1f) * 0.35f
    val swatchColor =
        Color(
            red = red.coerceIn(0f, 1f),
            green = green.coerceIn(0f, 1f),
            blue = blue.coerceIn(0f, 1f),
            alpha = swatchAlpha,
        )
    Box(
        modifier =
            modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .border(
                    width = 1.5.dp,
                    color =
                        if (enabled && alpha > 0f) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                    shape = CircleShape,
                ),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(swatchColor),
        )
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
    val labelColor =
        if (enabled) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
        }
    val valueColor =
        if (enabled) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        }
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = labelColor,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = valueColor,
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
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color =
                if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            options.forEach { option ->
                FilterChip(
                    selected = option.value == selectedValue,
                    onClick = { onSelect(option.value) },
                    enabled = enabled,
                    shape = RoundedCornerShape(12.dp),
                    colors =
                        FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ),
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
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FilterChip(
                selected = true,
                onClick = onExitCompactPreview,
                shape = RoundedCornerShape(12.dp),
                colors =
                    FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                label = { Text(stringResource(R.string.preview), maxLines = 1) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Visibility,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
            Text(
                text = stringResource(R.string.filter),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            ColorFilterSwatch(
                red = state.red,
                green = state.green,
                blue = state.blue,
                alpha = state.alpha,
                enabled = state.colorFilterEnabled,
            )
            Switch(checked = state.colorFilterEnabled, onCheckedChange = onColorFilterEnabledChange)
        }
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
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
                item { SheetCardDivider() }
                item {
                    SheetSwitchRow(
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
