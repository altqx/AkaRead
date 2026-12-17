package eu.kanade.tachiyomi.ui.setting.compose.appearance

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.setting.compose.CategoryHeader
import eu.kanade.tachiyomi.ui.setting.compose.ListPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.SwitchPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.rememberScrollToKeyEffect
import eu.kanade.tachiyomi.util.system.SideNavMode
import eu.kanade.tachiyomi.util.system.Themes
import eu.kanade.tachiyomi.data.preference.PreferenceKeys as Keys

@Composable
fun AppearanceScreen(
    lightThemes: List<Themes>,
    darkThemes: List<Themes>,
    lightTheme: Themes,
    darkTheme: Themes,
    nightMode: Int,
    followSystemTheme: Boolean,
    themeDarkAmoled: Boolean,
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
    onLightThemeClick: (Themes) -> Unit,
    onDarkThemeClick: (Themes) -> Unit,
    onFollowSystemThemeChange: (Boolean) -> Unit,
    onThemeDarkAmoledChange: (Boolean) -> Unit,
    onUseLargeToolbarChange: (Boolean) -> Unit,
    onShowChapterMissingWarningsChange: (Boolean) -> Unit,
    onThemeMangaDetailsChange: (Boolean) -> Unit,
    onRenderDescriptionImagesChange: (Boolean) -> Unit,
    onHideBottomNavOnScrollChange: (Boolean) -> Unit,
    onBlurBarsEnabledChange: (Boolean) -> Unit,
    onSideNavIconAlignmentChange: (Int) -> Unit,
    onSideNavModeChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    var showAlignmentDialog by remember { mutableStateOf(false) }
    var showSideNavModeDialog by remember { mutableStateOf(false) }

    val alignmentValues = listOf(0, 1, 2)
    val alignmentLabels =
        listOf(
            stringResource(R.string.top),
            stringResource(R.string.center),
            stringResource(R.string.bottom),
        )
    val sideNavModeSummary =
        SideNavMode.entries.firstOrNull { it.prefValue == sideNavMode }?.let { sideNavEntry ->
            stringResource(sideNavEntry.stringRes)
        }

    Box(modifier = modifier.fillMaxSize()) {
        val listState = rememberLazyListState()
        val keyToIndex =
            remember(nightMode, showSideNavIconAlignment) {
                buildMap {
                    var index = 0
                    put("pref_category_app_theme", index++)
                    put("theme_preference", index++)
                    put("night_mode_switch", index++)
                    if (nightMode != AppCompatDelegate.MODE_NIGHT_NO) {
                        put(Keys.themeDarkAmoled, index++)
                    }
                    put("use_large_toolbar", index++)
                    put("pref_category_details_page", index++)
                    put(Keys.showChapterMissingWarnings, index++)
                    put(Keys.themeMangaDetails, index++)
                    put(Keys.renderDescriptionImages, index++)
                    index++
                    put("pref_category_navigation", index++)
                    put(Keys.hideBottomNavOnScroll, index++)
                    put("blur_bars", index++)
                    if (showSideNavIconAlignment) {
                        put(Keys.sideNavIconAlignment, index++)
                    }
                    put(Keys.sideNavMode, index++)
                    put("by_default_side_nav_info", index++)
                }
            }
        val highlightedKey = rememberScrollToKeyEffect(listState, keyToIndex)
        val highlightedBackground = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
        ) {
            item(key = "pref_category_app_theme") {
                CategoryHeader(
                    modifier = if (highlightedKey == "pref_category_app_theme") Modifier.background(highlightedBackground) else Modifier,
                    title = stringResource(R.string.app_theme),
                )
            }
            item(key = "theme_preference") {
                ThemePickerSection(
                    lightThemes = lightThemes,
                    darkThemes = darkThemes,
                    lightTheme = lightTheme,
                    darkTheme = darkTheme,
                    nightMode = nightMode,
                    systemInDarkTheme = systemInDarkTheme,
                    amoledDark = themeDarkAmoled,
                    onLightThemeClick = onLightThemeClick,
                    onDarkThemeClick = onDarkThemeClick,
                )
            }
            item(key = "night_mode_switch") {
                SwitchPreferenceRow(
                    modifier = if (highlightedKey == "night_mode_switch") Modifier.background(highlightedBackground) else Modifier,
                    title = stringResource(R.string.follow_system_theme),
                    checked = followSystemTheme,
                    onCheckedChange = onFollowSystemThemeChange,
                )
            }
            if (nightMode != AppCompatDelegate.MODE_NIGHT_NO) {
                item(key = Keys.themeDarkAmoled) {
                    SwitchPreferenceRow(
                        modifier = if (highlightedKey == Keys.themeDarkAmoled) Modifier.background(highlightedBackground) else Modifier,
                        title = stringResource(R.string.pure_black_dark_mode),
                        checked = themeDarkAmoled,
                        onCheckedChange = onThemeDarkAmoledChange,
                    )
                }
            }
            item(key = "use_large_toolbar") {
                SwitchPreferenceRow(
                    modifier = if (highlightedKey == "use_large_toolbar") Modifier.background(highlightedBackground) else Modifier,
                    title = stringResource(R.string.expanded_toolbar),
                    summary = stringResource(R.string.show_larger_toolbar),
                    checked = useLargeToolbar,
                    onCheckedChange = onUseLargeToolbarChange,
                )
            }
            item(key = "pref_category_details_page") {
                CategoryHeader(
                    modifier = if (highlightedKey == "pref_category_details_page") Modifier.background(highlightedBackground) else Modifier,
                    title = stringResource(R.string.details_page),
                )
            }
            item(key = Keys.showChapterMissingWarnings) {
                SwitchPreferenceRow(
                    modifier =
                        if (highlightedKey ==
                            Keys.showChapterMissingWarnings
                        ) {
                            Modifier.background(highlightedBackground)
                        } else {
                            Modifier
                        },
                    title = stringResource(R.string.show_missing_chapters),
                    summary = stringResource(R.string.show_missing_chapters_summary),
                    checked = showChapterMissingWarnings,
                    onCheckedChange = onShowChapterMissingWarningsChange,
                )
            }
            item(key = Keys.themeMangaDetails) {
                SwitchPreferenceRow(
                    modifier = if (highlightedKey == Keys.themeMangaDetails) Modifier.background(highlightedBackground) else Modifier,
                    title = stringResource(R.string.theme_buttons_based_on_cover),
                    checked = themeMangaDetails,
                    onCheckedChange = onThemeMangaDetailsChange,
                )
            }
            item(key = Keys.renderDescriptionImages) {
                SwitchPreferenceRow(
                    modifier = if (highlightedKey == Keys.renderDescriptionImages) Modifier.background(highlightedBackground) else Modifier,
                    title = stringResource(R.string.render_description_images),
                    summary = stringResource(R.string.render_description_images_summary),
                    checked = renderDescriptionImages,
                    onCheckedChange = onRenderDescriptionImagesChange,
                )
            }
            item(key = "show_chapter_missing_warnings_duplicate") {
                SwitchPreferenceRow(
                    modifier =
                        if (highlightedKey ==
                            "show_chapter_missing_warnings_duplicate"
                        ) {
                            Modifier.background(highlightedBackground)
                        } else {
                            Modifier
                        },
                    title = stringResource(R.string.show_missing_chapters),
                    summary = stringResource(R.string.show_missing_chapters_summary),
                    checked = showChapterMissingWarnings,
                    onCheckedChange = onShowChapterMissingWarningsChange,
                )
            }
            item(key = "pref_category_navigation") {
                CategoryHeader(
                    modifier = if (highlightedKey == "pref_category_navigation") Modifier.background(highlightedBackground) else Modifier,
                    title = stringResource(R.string.navigation),
                )
            }
            item(key = Keys.hideBottomNavOnScroll) {
                SwitchPreferenceRow(
                    modifier = if (highlightedKey == Keys.hideBottomNavOnScroll) Modifier.background(highlightedBackground) else Modifier,
                    title = stringResource(R.string.hide_bottom_nav),
                    summary = stringResource(R.string.hides_on_scroll),
                    checked = hideBottomNavOnScroll,
                    onCheckedChange = onHideBottomNavOnScrollChange,
                )
            }
            item(key = "blur_bars") {
                SwitchPreferenceRow(
                    modifier = if (highlightedKey == "blur_bars") Modifier.background(highlightedBackground) else Modifier,
                    title = stringResource(R.string.pref_blur_bars),
                    summary = stringResource(R.string.pref_blur_bars_summary),
                    checked = blurBarsEnabled,
                    onCheckedChange = onBlurBarsEnabledChange,
                )
            }
            if (showSideNavIconAlignment) {
                item(key = Keys.sideNavIconAlignment) {
                    ListPreferenceRow(
                        modifier =
                            if (highlightedKey ==
                                Keys.sideNavIconAlignment
                            ) {
                                Modifier.background(highlightedBackground)
                            } else {
                                Modifier
                            },
                        title = stringResource(R.string.side_nav_icon_alignment),
                        summary = alignmentLabels.getOrNull(alignmentValues.indexOf(sideNavIconAlignment)),
                        onClick = { showAlignmentDialog = true },
                    )
                }
            }
            item(key = Keys.sideNavMode) {
                ListPreferenceRow(
                    modifier = if (highlightedKey == Keys.sideNavMode) Modifier.background(highlightedBackground) else Modifier,
                    title = stringResource(R.string.use_side_navigation),
                    summary = sideNavModeSummary,
                    onClick = { showSideNavModeDialog = true },
                )
            }
            item(key = "by_default_side_nav_info") {
                InfoPreferenceRow(text = stringResource(R.string.by_default_side_nav_info))
            }
        }

        if (showAlignmentDialog) {
            SingleChoicePreferenceDialog(
                title = stringResource(R.string.side_nav_icon_alignment),
                options = alignmentLabels,
                selectedIndex = alignmentValues.indexOf(sideNavIconAlignment),
                onSelect = { index ->
                    onSideNavIconAlignmentChange(alignmentValues[index])
                    showAlignmentDialog = false
                },
                onDismiss = { showAlignmentDialog = false },
            )
        }
        if (showSideNavModeDialog) {
            SingleChoicePreferenceDialog(
                title = stringResource(R.string.use_side_navigation),
                options = SideNavMode.entries.map { stringResource(it.stringRes) },
                selectedIndex = SideNavMode.entries.indexOfFirst { it.prefValue == sideNavMode },
                onSelect = { index ->
                    onSideNavModeChange(SideNavMode.entries[index].prefValue)
                    showSideNavModeDialog = false
                },
                onDismiss = { showSideNavModeDialog = false },
            )
        }
    }
}

@Composable
private fun InfoPreferenceRow(text: String) {
    Row(
        modifier =
            Modifier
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
        )
    }
}

@Composable
private fun SingleChoicePreferenceDialog(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(android.R.string.cancel))
            }
        },
        title = { Text(text = title) },
        text = {
            Column {
                options.forEachIndexed { index, option ->
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(index) }
                                .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = index == selectedIndex,
                            onClick = { onSelect(index) },
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = option)
                    }
                }
            }
        },
    )
}
