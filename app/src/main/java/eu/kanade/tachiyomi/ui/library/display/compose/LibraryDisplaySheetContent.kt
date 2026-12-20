package eu.kanade.tachiyomi.ui.library.display.compose

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fredporciuncula.flow.preferences.Preference
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.ui.base.controller.compose.DialogSpinnerField
import eu.kanade.tachiyomi.ui.library.LibraryController
import eu.kanade.tachiyomi.util.system.toInt
import eu.kanade.tachiyomi.util.view.numberOfRowsForValue
import kotlin.math.min
import kotlin.math.roundToInt

private enum class LibraryDisplayTab(
    @StringRes val titleRes: Int,
) {
    Display(R.string.display),
    Badges(R.string.badges),
    Categories(R.string.categories),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryDisplaySheetContent(
    preferences: PreferencesHelper,
    libraryController: LibraryController?,
    showSettingsButton: Boolean,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedTab by remember { mutableStateOf(LibraryDisplayTab.Display) }
    val maxHeight = (LocalConfiguration.current.screenHeightDp - 125).dp

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PrimaryTabRow(
                selectedTabIndex = selectedTab.ordinal,
                modifier = Modifier.weight(1f),
            ) {
                LibraryDisplayTab.entries.forEach { tab ->
                    Tab(
                        selected = tab == selectedTab,
                        onClick = { selectedTab = tab },
                        text = {
                            Text(
                                text = stringResource(tab.titleRes),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
            if (showSettingsButton) {
                IconButton(onClick = onSettingsClick) {
                    Icon(
                        painter = painterResource(R.drawable.ic_outline_settings_24dp),
                        contentDescription = stringResource(R.string.more_library_settings),
                    )
                }
            }
        }

        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 12.dp),
        ) {
            when (selectedTab) {
                LibraryDisplayTab.Display -> LibraryDisplayTabContent(preferences)
                LibraryDisplayTab.Badges -> LibraryBadgesTabContent(preferences, libraryController)
                LibraryDisplayTab.Categories -> LibraryCategoryTabContent(preferences, libraryController)
            }
        }
    }
}

@Composable
private fun LibraryDisplayTabContent(preferences: PreferencesHelper) {
    var displayMode by remember { mutableIntStateOf(preferences.libraryLayout().get()) }
    val displayLabels =
        listOf(
            stringResource(R.string.list),
            stringResource(R.string.compact_grid),
            stringResource(R.string.comfortable_grid),
            stringResource(R.string.cover_only_grid),
        )
    displayLabels.forEachIndexed { index, label ->
        PrefRadioRow(
            label = label,
            selected = displayMode == index,
            onSelect = {
                displayMode = index
                preferences.libraryLayout().set(index)
            },
        )
    }

    val density = LocalDensity.current
    val widthPx =
        with(density) {
            LocalConfiguration.current.screenWidthDp.dp
                .roundToPx()
        }
    var sliderValue by remember {
        mutableFloatStateOf(((preferences.gridSize().get() + .5f) * 2f).roundToInt().toFloat())
    }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.grid_size),
                style = MaterialTheme.typography.bodyMedium,
                fontSize = 15.sp,
            )
            Text(
                text = stringResource(R.string._per_row, widthPx.numberOfRowsForValue(sliderValue)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Slider(
                value = sliderValue,
                onValueChange = { sliderValue = it },
                onValueChangeFinished = {
                    preferences.gridSize().set((sliderValue / 2f) - .5f)
                },
                valueRange = 0f..7f,
                steps = 6,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            TextButton(
                onClick = {
                    sliderValue = 3f
                    preferences.gridSize().set((3f / 2f) - .5f)
                },
            ) {
                Text(stringResource(R.string.reset))
            }
        }
    }

    var uniformGrid by remember { mutableStateOf(preferences.uniformGrid().get()) }
    PrefCheckboxRow(
        label = AnnotatedString(stringResource(R.string.uniform_grid_covers)),
        checked = uniformGrid,
        onCheckedChange = {
            uniformGrid = it
            preferences.uniformGrid().set(it)
        },
    )

    var staggeredGrid by remember { mutableStateOf(preferences.useStaggeredGrid().get()) }
    val staggeredLabel =
        buildAnnotatedString {
            append(stringResource(R.string.use_staggered_grid))
            withStyle(
                SpanStyle(
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                ),
            ) {
                append(stringResource(R.string.beta))
            }
        }
    PrefCheckboxRow(
        label = staggeredLabel,
        checked = staggeredGrid,
        enabled = !uniformGrid,
        onCheckedChange = {
            staggeredGrid = it
            preferences.useStaggeredGrid().set(it)
        },
    )

    var outlineOnCovers by remember { mutableStateOf(preferences.outlineOnCovers().get()) }
    PrefCheckboxRow(
        label = AnnotatedString(stringResource(R.string.show_outline_around_covers)),
        checked = outlineOnCovers,
        onCheckedChange = {
            outlineOnCovers = it
            preferences.outlineOnCovers().set(it)
        },
    )
}

@Composable
private fun LibraryBadgesTabContent(
    preferences: PreferencesHelper,
    libraryController: LibraryController?,
) {
    var unreadBadgeType by remember { mutableIntStateOf(preferences.unreadBadgeType().get()) }
    val unreadLabels =
        listOf(
            stringResource(R.string.hide_unread_badges),
            stringResource(R.string.show_unread_badges),
            stringResource(R.string.show_unread_count),
        )
    unreadLabels.forEachIndexed { index, label ->
        PrefRadioRow(
            label = label,
            selected = unreadBadgeType == index,
            onSelect = {
                unreadBadgeType = index
                preferences.unreadBadgeType().set(index)
                libraryController?.presenter?.requestUnreadBadgesUpdate()
            },
        )
    }

    PrefBooleanCheckboxRow(preferences.hideStartReadingButton(), R.string.hide_start_reading_button, topMargin = 12)
    PrefBooleanCheckboxRow(
        pref = preferences.downloadBadge(),
        labelRes = R.string.download_badge,
        onCheckedChange = { libraryController?.presenter?.requestDownloadBadgesUpdate() },
    )
    PrefBooleanCheckboxRow(
        pref = preferences.languageBadge(),
        labelRes = R.string.language_badge,
        onCheckedChange = { libraryController?.presenter?.requestLanguageBadgesUpdate() },
    )
    PrefBooleanCheckboxRow(preferences.sourceBadge(), R.string.source_badge)
    PrefBooleanCheckboxRow(preferences.categoryNumberOfItems(), R.string.show_number_of_items)
}

@Composable
private fun LibraryCategoryTabContent(
    preferences: PreferencesHelper,
    libraryController: LibraryController?,
) {
    var showAll by remember { mutableStateOf(preferences.showAllCategories().get()) }
    var categoryShow by remember { mutableStateOf(preferences.showCategoryInTitle().get()) }

    PrefCheckboxRow(
        label = AnnotatedString(stringResource(R.string.always_show_current_category)),
        checked = categoryShow,
        enabled = showAll,
        onCheckedChange = {
            categoryShow = it
            preferences.showCategoryInTitle().set(it)
            libraryController?.showMiniBar()
        },
    )

    PrefCheckboxRow(
        label = AnnotatedString(stringResource(R.string.show_all_categories)),
        checked = showAll,
        onCheckedChange = {
            showAll = it
            preferences.showAllCategories().set(it)
            libraryController?.presenter?.getLibrary()
        },
    )

    var dynamicToBottom by remember { mutableStateOf(preferences.collapsedDynamicAtBottom().get()) }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .toggleable(
                    value = dynamicToBottom,
                    role = Role.Checkbox,
                    onValueChange = {
                        dynamicToBottom = it
                        preferences.collapsedDynamicAtBottom().set(it)
                        libraryController?.presenter?.getLibrary()
                    },
                ).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = dynamicToBottom,
            onCheckedChange = null,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(stringResource(R.string.move_dynamic_to_bottom), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(R.string.when_grouping_by_sources_tags),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    PrefBooleanCheckboxRow(preferences.showEmptyCategoriesWhileFiltering(), R.string.show_categories_while_filtering) {
        libraryController?.presenter?.requestFilterUpdate()
    }

    var hideHopper by remember {
        mutableIntStateOf(
            min(
                2,
                preferences.hideHopper().get().toInt() * 2 + preferences.autohideHopper().get().toInt(),
            ),
        )
    }
    DialogSpinnerField(
        label = stringResource(R.string.hide_category_hopper),
        entries = stringArrayResource(R.array.hide_hopper).toList(),
        selectedIndex = hideHopper,
        onSelect = {
            hideHopper = it
            preferences.hideHopper().set(it == 2)
            preferences.autohideHopper().set(it == 1)
            libraryController?.hideHopper(it == 2)
            libraryController?.resetHopperY()
        },
        modifier = Modifier.padding(start = 18.dp, end = 12.dp),
    )

    var hopperLongPress by remember { mutableIntStateOf(preferences.hopperLongPressAction().get()) }
    DialogSpinnerField(
        label = stringResource(R.string.category_hopper_long_press),
        entries = stringArrayResource(R.array.hopper_long_press).toList(),
        selectedIndex = hopperLongPress,
        onSelect = {
            hopperLongPress = it
            preferences.hopperLongPressAction().set(it)
        },
        modifier = Modifier.padding(start = 18.dp, end = 12.dp),
    )

    if (libraryController != null) {
        TextButton(
            onClick = { libraryController.showCategoriesController() },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        ) {
            Text(stringResource(R.string.add_edit_categories))
        }
    }
}

@Composable
private fun PrefRadioRow(
    label: String,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .selectable(selected = selected, onClick = onSelect, role = Role.RadioButton)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(modifier = Modifier.width(12.dp))
        Text(text = label, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
    }
}

@Composable
private fun PrefCheckboxRow(
    label: AnnotatedString,
    checked: Boolean,
    enabled: Boolean = true,
    topMargin: Int = 0,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = topMargin.dp)
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    role = Role.Checkbox,
                    onValueChange = onCheckedChange,
                ).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color =
                if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
        )
    }
}

@Composable
private fun PrefBooleanCheckboxRow(
    pref: Preference<Boolean>,
    @StringRes labelRes: Int,
    topMargin: Int = 0,
    onCheckedChange: ((Boolean) -> Unit)? = null,
) {
    var checked by remember(pref) { mutableStateOf(pref.get()) }
    PrefCheckboxRow(
        label = AnnotatedString(stringResource(labelRes)),
        checked = checked,
        topMargin = topMargin,
        onCheckedChange = {
            checked = it
            pref.set(it)
            onCheckedChange?.invoke(it)
        },
    )
}
