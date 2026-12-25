package app.akaread.ui.setting.compose.appearance

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.data.preference.PreferenceValues.RelativeTime
import app.akaread.data.preference.PreferenceValues.TimeFormat
import app.akaread.presentation.theme.AkaCustomThemeDocument
import app.akaread.ui.setting.compose.ClickPreferenceRow
import app.akaread.ui.setting.compose.ConnectedTogglePreferenceRow
import app.akaread.ui.setting.compose.InfoBannerCard
import app.akaread.ui.setting.compose.ListPreferenceRow
import app.akaread.ui.setting.compose.SegmentedPreferenceGroup
import app.akaread.ui.setting.compose.SingleChoiceDialog
import app.akaread.ui.setting.compose.SwitchPreferenceRow
import app.akaread.ui.setting.compose.rememberScrollToKeyEffect
import app.akaread.ui.setting.compose.rememberSettingsSurfacePalette
import app.akaread.util.system.SideNavMode
import app.akaread.util.system.Themes
import app.akaread.data.preference.PreferenceKeys as Keys

@Composable
fun AppearanceScreen(
    lightThemes: List<Themes>,
    darkThemes: List<Themes>,
    lightTheme: Themes,
    darkTheme: Themes,
    nightMode: Int,
    followSystemTheme: Boolean,
    themeDarkAmoled: Boolean,
    themeColoredAmoled: Boolean = false,
    customThemes: List<AkaCustomThemeDocument> = emptyList(),
    activeLightCustomThemeId: String = "",
    activeDarkCustomThemeId: String = "",
    trueEinkMode: Boolean = false,
    trueEinkBoldTypography: Boolean = false,
    paginatedLibraryMode: Boolean = false,
    systemInDarkTheme: Boolean,
    useLargeToolbar: Boolean,
    showChapterMissingWarnings: Boolean,
    themeMangaDetails: Boolean,
    renderDescriptionImages: Boolean,
    hideBottomNavOnScroll: Boolean,
    blurBarsEnabled: Boolean,
    showSideNavIconAlignment: Boolean,
    sideNavIconAlignment: Int,
    sideNavMode: Int,
    timeFormat: TimeFormat,
    timeFormatLabels: Map<TimeFormat, String>,
    relativeTime: Int,
    formattedDateNow: String,
    onLightThemeClick: (Themes) -> Unit,
    onDarkThemeClick: (Themes) -> Unit,
    onNightModeChange: (Int) -> Unit = {},
    onFollowSystemThemeChange: (Boolean) -> Unit,
    onThemeDarkAmoledChange: (Boolean) -> Unit,
    onThemeColoredAmoledChange: (Boolean) -> Unit = {},
    onImportCustomThemeJson: (String) -> Unit = {},
    onImportCustomThemeFileClick: () -> Unit = {},
    onExportCurrentThemeJsonClick: () -> Unit = {},
    onApplyCustomLightTheme: (String) -> Unit = {},
    onApplyCustomDarkTheme: (String) -> Unit = {},
    onCopyCustomThemeJson: (AkaCustomThemeDocument) -> Unit = {},
    onShareCustomThemeJson: (AkaCustomThemeDocument) -> Unit = {},
    onDeleteCustomTheme: (String) -> Unit = {},
    onTrueEinkModeChange: (Boolean) -> Unit = {},
    onTrueEinkBoldTypographyChange: (Boolean) -> Unit = {},
    onPaginatedLibraryModeChange: (Boolean) -> Unit = {},
    onUseLargeToolbarChange: (Boolean) -> Unit,
    onShowChapterMissingWarningsChange: (Boolean) -> Unit,
    onThemeMangaDetailsChange: (Boolean) -> Unit,
    onRenderDescriptionImagesChange: (Boolean) -> Unit,
    onHideBottomNavOnScrollChange: (Boolean) -> Unit,
    onBlurBarsEnabledChange: (Boolean) -> Unit,
    onSideNavIconAlignmentChange: (Int) -> Unit,
    onSideNavModeChange: (Int) -> Unit,
    onTimeFormatChange: (TimeFormat) -> Unit,
    onRelativeTimeChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    var showAlignmentDialog by remember { mutableStateOf(false) }
    var showSideNavModeDialog by remember { mutableStateOf(false) }
    var showTimeFormatDialog by remember { mutableStateOf(false) }
    var showRelativeTimeDialog by remember { mutableStateOf(false) }
    var showImportThemeDialog by remember { mutableStateOf(false) }

    val alignmentValues = listOf(0, 1, 2)
    val alignmentLabels =
        listOf(
            stringResource(R.string.top),
            stringResource(R.string.center),
            stringResource(R.string.bottom),
        )
    val themeModeOptions =
        listOf(
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM to stringResource(R.string.settings_theme_mode_system),
            AppCompatDelegate.MODE_NIGHT_NO to stringResource(R.string.settings_theme_mode_light),
            AppCompatDelegate.MODE_NIGHT_YES to stringResource(R.string.settings_theme_mode_dark),
        )
    val normalizedNightMode =
        when (nightMode) {
            AppCompatDelegate.MODE_NIGHT_NO, AppCompatDelegate.MODE_NIGHT_YES -> nightMode
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
    val sideNavModeSummary =
        SideNavMode.entries.firstOrNull { it.prefValue == sideNavMode }?.let { sideNavEntry ->
            stringResource(sideNavEntry.stringRes)
        }
    val relativeTimeLabel = stringResource(RelativeTime.titleResId(relativeTime))
    val relativeTimeSummary =
        if (relativeTime == RelativeTime.OFF) {
            relativeTimeLabel
        } else {
            val example =
                stringResource(
                    R.string.pref_relative_format_summary,
                    stringResource(R.string.relative_time_today),
                    formattedDateNow,
                )
            "$relativeTimeLabel • $example"
        }

    val palette = rememberSettingsSurfacePalette()

    Box(modifier = modifier.fillMaxSize()) {
        val listState = rememberLazyListState()
        val keyToIndex =
            remember {
                buildMap {
                    put("pref_category_app_theme", 0)
                    put("theme_preference", 0)
                    put("night_mode_switch", 0)
                    put(Keys.themeDarkAmoled, 0)
                    put(Keys.themeColoredAmoled, 0)
                    put(Keys.trueEinkMode, 0)
                    put(Keys.trueEinkBoldTypography, 0)
                    put(Keys.paginatedLibraryMode, 0)
                    put("use_large_toolbar", 0)
                    put("pref_category_custom_themes", 1)
                    put("pref_category_details_page", 2)
                    put(Keys.showChapterMissingWarnings, 2)
                    put(Keys.themeMangaDetails, 2)
                    put(Keys.renderDescriptionImages, 2)
                    put("pref_category_navigation", 3)
                    put(Keys.hideBottomNavOnScroll, 3)
                    put("blur_bars", 3)
                    put(Keys.sideNavIconAlignment, 3)
                    put(Keys.sideNavMode, 3)
                    put("by_default_side_nav_info", 4)
                    put("pref_category_date_time", 5)
                    put(Keys.timeFormat, 5)
                    put(Keys.relativeTime, 5)
                }
            }
        val highlightedKey = rememberScrollToKeyEffect(listState, keyToIndex)

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(
                    top = contentPadding.calculateTopPadding() + 4.dp,
                    bottom = contentPadding.calculateBottomPadding() + 24.dp,
                ),
        ) {
            item(key = "group_app_theme") {
                SegmentedPreferenceGroup(
                    title = stringResource(R.string.app_theme),
                    headerHighlighted = highlightedKey == "pref_category_app_theme",
                ) {
                    item { shapes ->
                        ConnectedTogglePreferenceRow(
                            title = stringResource(R.string.settings_theme_mode),
                            options = themeModeOptions,
                            selectedValue = normalizedNightMode,
                            onSelect = { selectedMode ->
                                if (selectedMode == AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM) {
                                    onFollowSystemThemeChange(true)
                                } else {
                                    onNightModeChange(selectedMode)
                                }
                            },
                            shapes = shapes,
                            highlighted = highlightedKey == "night_mode_switch",
                        )
                    }
                    item { shapes ->
                        Surface(
                            shape = shapes.shape,
                            color = palette.card,
                            border = palette.cardBorder?.let { BorderStroke(1.dp, it) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            ThemePickerSection(
                                lightThemes = lightThemes,
                                darkThemes = darkThemes,
                                lightTheme = lightTheme,
                                darkTheme = darkTheme,
                                nightMode = nightMode,
                                systemInDarkTheme = systemInDarkTheme,
                                amoledDark = themeDarkAmoled,
                                coloredAmoled = themeColoredAmoled,
                                hasActiveCustomLight = activeLightCustomThemeId.isNotEmpty(),
                                hasActiveCustomDark = activeDarkCustomThemeId.isNotEmpty(),
                                onLightThemeClick = onLightThemeClick,
                                onDarkThemeClick = onDarkThemeClick,
                                modifier = Modifier.padding(vertical = 10.dp),
                            )
                        }
                    }
                    if (nightMode != AppCompatDelegate.MODE_NIGHT_NO) {
                        item { shapes ->
                            SwitchPreferenceRow(
                                title = stringResource(R.string.pure_black_dark_mode),
                                checked = themeDarkAmoled,
                                onCheckedChange = onThemeDarkAmoledChange,
                                shapes = shapes,
                                highlighted = highlightedKey == Keys.themeDarkAmoled,
                            )
                        }
                        if (themeDarkAmoled) {
                            item { shapes ->
                                SwitchPreferenceRow(
                                    title = stringResource(R.string.sys_colored_amoled),
                                    summary = stringResource(R.string.sys_colored_amoled_summary),
                                    checked = themeColoredAmoled,
                                    onCheckedChange = onThemeColoredAmoledChange,
                                    shapes = shapes,
                                    highlighted = highlightedKey == Keys.themeColoredAmoled,
                                )
                            }
                        }
                    }
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.true_eink_mode),
                            summary = stringResource(R.string.true_eink_mode_summary),
                            checked = trueEinkMode,
                            onCheckedChange = onTrueEinkModeChange,
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.trueEinkMode,
                        )
                    }
                    if (trueEinkMode) {
                        item { shapes ->
                            SwitchPreferenceRow(
                                title = stringResource(R.string.true_eink_bold_typography),
                                summary = stringResource(R.string.true_eink_bold_typography_summary),
                                checked = trueEinkBoldTypography,
                                onCheckedChange = onTrueEinkBoldTypographyChange,
                                shapes = shapes,
                                highlighted = highlightedKey == Keys.trueEinkBoldTypography,
                            )
                        }
                    }
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.paginated_library_mode),
                            summary = stringResource(R.string.paginated_library_mode_summary),
                            checked = paginatedLibraryMode,
                            onCheckedChange = onPaginatedLibraryModeChange,
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.paginatedLibraryMode,
                        )
                    }
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.expanded_toolbar),
                            summary = stringResource(R.string.show_larger_toolbar),
                            checked = useLargeToolbar,
                            onCheckedChange = onUseLargeToolbarChange,
                            shapes = shapes,
                            highlighted = highlightedKey == "use_large_toolbar",
                        )
                    }
                }
            }

            item(key = "group_custom_themes") {
                SegmentedPreferenceGroup(
                    title = stringResource(R.string.sys_custom_themes),
                    headerHighlighted = highlightedKey == "pref_category_custom_themes",
                ) {
                    customThemes.forEach { customTheme ->
                        item { shapes ->
                            Surface(
                                shape = shapes.shape,
                                color = palette.card,
                                border = palette.cardBorder?.let { BorderStroke(1.dp, it) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                CustomThemeItemRow(
                                    theme = customTheme,
                                    isActiveLight = activeLightCustomThemeId == customTheme.id,
                                    isActiveDark = activeDarkCustomThemeId == customTheme.id,
                                    onApplyLight = { onApplyCustomLightTheme(customTheme.id) },
                                    onApplyDark = { onApplyCustomDarkTheme(customTheme.id) },
                                    onCopyJson = { onCopyCustomThemeJson(customTheme) },
                                    onShareJson = { onShareCustomThemeJson(customTheme) },
                                    onDelete = { onDeleteCustomTheme(customTheme.id) },
                                )
                            }
                        }
                    }
                    item { shapes ->
                        ClickPreferenceRow(
                            title = stringResource(R.string.sys_custom_theme_import_json),
                            summary = if (customThemes.isEmpty()) stringResource(R.string.sys_custom_themes_empty) else null,
                            onClick = { showImportThemeDialog = true },
                            shapes = shapes,
                        )
                    }
                    item { shapes ->
                        ClickPreferenceRow(
                            title = stringResource(R.string.sys_custom_theme_import_file),
                            onClick = onImportCustomThemeFileClick,
                            shapes = shapes,
                        )
                    }
                    item { shapes ->
                        ClickPreferenceRow(
                            title = stringResource(R.string.sys_custom_theme_export_json),
                            onClick = onExportCurrentThemeJsonClick,
                            shapes = shapes,
                        )
                    }
                }
            }

            item(key = "group_details_page") {
                SegmentedPreferenceGroup(
                    title = stringResource(R.string.details_page),
                    headerHighlighted = highlightedKey == "pref_category_details_page",
                ) {
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.show_missing_chapters),
                            summary = stringResource(R.string.show_missing_chapters_summary),
                            checked = showChapterMissingWarnings,
                            onCheckedChange = onShowChapterMissingWarningsChange,
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.showChapterMissingWarnings,
                        )
                    }
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.theme_buttons_based_on_cover),
                            checked = themeMangaDetails,
                            onCheckedChange = onThemeMangaDetailsChange,
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.themeMangaDetails,
                        )
                    }
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.render_description_images),
                            summary = stringResource(R.string.render_description_images_summary),
                            checked = renderDescriptionImages,
                            onCheckedChange = onRenderDescriptionImagesChange,
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.renderDescriptionImages,
                        )
                    }
                }
            }

            item(key = "group_navigation") {
                SegmentedPreferenceGroup(
                    title = stringResource(R.string.navigation),
                    headerHighlighted = highlightedKey == "pref_category_navigation",
                ) {
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.hide_bottom_nav),
                            summary = stringResource(R.string.hides_on_scroll),
                            checked = hideBottomNavOnScroll,
                            onCheckedChange = onHideBottomNavOnScrollChange,
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.hideBottomNavOnScroll,
                        )
                    }
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.pref_blur_bars),
                            summary = stringResource(R.string.pref_blur_bars_summary),
                            checked = blurBarsEnabled,
                            onCheckedChange = onBlurBarsEnabledChange,
                            shapes = shapes,
                            highlighted = highlightedKey == "blur_bars",
                        )
                    }
                    if (showSideNavIconAlignment) {
                        item { shapes ->
                            ListPreferenceRow(
                                title = stringResource(R.string.side_nav_icon_alignment),
                                summary = alignmentLabels.getOrNull(alignmentValues.indexOf(sideNavIconAlignment)),
                                onClick = { showAlignmentDialog = true },
                                shapes = shapes,
                                highlighted = highlightedKey == Keys.sideNavIconAlignment,
                            )
                        }
                    }
                    item { shapes ->
                        ListPreferenceRow(
                            title = stringResource(R.string.use_side_navigation),
                            summary = sideNavModeSummary,
                            onClick = { showSideNavModeDialog = true },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.sideNavMode,
                        )
                    }
                }
            }

            item(key = "by_default_side_nav_info") {
                InfoBannerCard(text = stringResource(R.string.by_default_side_nav_info))
            }

            item(key = "group_date_time") {
                SegmentedPreferenceGroup(
                    title = stringResource(R.string.pref_date_time),
                    headerHighlighted = highlightedKey == "pref_category_date_time",
                ) {
                    item { shapes ->
                        ListPreferenceRow(
                            title = stringResource(R.string.pref_time_format),
                            summary = timeFormatLabels[timeFormat],
                            onClick = { showTimeFormatDialog = true },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.timeFormat,
                        )
                    }
                    item { shapes ->
                        ListPreferenceRow(
                            title = stringResource(R.string.pref_relative_format),
                            summary = relativeTimeSummary,
                            onClick = { showRelativeTimeDialog = true },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.relativeTime,
                        )
                    }
                }
            }
        }

        if (showAlignmentDialog) {
            SingleChoiceDialog(
                title = stringResource(R.string.side_nav_icon_alignment),
                options = alignmentValues.zip(alignmentLabels),
                selectedValue = sideNavIconAlignment,
                onSelect = { value ->
                    onSideNavIconAlignmentChange(value)
                    showAlignmentDialog = false
                },
                onDismiss = { showAlignmentDialog = false },
            )
        }
        if (showSideNavModeDialog) {
            SingleChoiceDialog(
                title = stringResource(R.string.use_side_navigation),
                options = SideNavMode.entries.map { it.prefValue to stringResource(it.stringRes) },
                selectedValue = sideNavMode,
                onSelect = { value ->
                    onSideNavModeChange(value)
                    showSideNavModeDialog = false
                },
                onDismiss = { showSideNavModeDialog = false },
            )
        }
        if (showTimeFormatDialog) {
            SingleChoiceDialog(
                title = stringResource(R.string.pref_time_format),
                options = TimeFormat.entries.map { it to (timeFormatLabels[it] ?: stringResource(it.titleResId)) },
                selectedValue = timeFormat,
                onSelect = { value ->
                    onTimeFormatChange(value)
                    showTimeFormatDialog = false
                },
                onDismiss = { showTimeFormatDialog = false },
            )
        }
        if (showRelativeTimeDialog) {
            SingleChoiceDialog(
                title = stringResource(R.string.pref_relative_format),
                options = RelativeTime.entries.map { it to stringResource(RelativeTime.titleResId(it)) },
                selectedValue = relativeTime,
                onSelect = { value ->
                    onRelativeTimeChange(value)
                    showRelativeTimeDialog = false
                },
                onDismiss = { showRelativeTimeDialog = false },
            )
        }
        if (showImportThemeDialog) {
            ImportThemeJsonDialog(
                onConfirm = { raw ->
                    onImportCustomThemeJson(raw)
                    showImportThemeDialog = false
                },
                onDismiss = { showImportThemeDialog = false },
            )
        }
    }
}
