package app.akaread.ui.library.display.compose

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.ViewModule
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fredporciuncula.flow.preferences.Preference
import app.akaread.R
import app.akaread.data.preference.PreferencesHelper
import app.akaread.presentation.core.components.ExpressiveSegmentedTabRow
import app.akaread.presentation.core.components.ExpressiveTabItem
import app.akaread.presentation.core.components.SheetCardDivider
import app.akaread.presentation.core.components.SheetCardGroup
import app.akaread.presentation.core.components.SheetDragHandle
import app.akaread.presentation.core.components.SheetSectionLabel
import app.akaread.presentation.core.components.SheetSwitchRow
import app.akaread.ui.library.LibraryController
import app.akaread.util.view.numberOfRowsForValue
import kotlin.math.min
import kotlin.math.roundToInt

private enum class LibraryDisplayTab(
    @StringRes val titleRes: Int,
) {
    Display(R.string.display),
    Badges(R.string.badges),
    Categories(R.string.categories),
}

private data class DisplayModeOption(
    val index: Int,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
)

private val DisplayModeOptions =
    listOf(
        DisplayModeOption(0, R.string.list, Icons.AutoMirrored.Rounded.ViewList),
        DisplayModeOption(1, R.string.compact_grid, Icons.Rounded.GridView),
        DisplayModeOption(2, R.string.comfortable_grid, Icons.Rounded.ViewModule),
        DisplayModeOption(3, R.string.cover_only_grid, Icons.Rounded.PhotoLibrary),
    )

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
        SheetDragHandle()

        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ExpressiveSegmentedTabRow(
                tabs =
                    LibraryDisplayTab.entries.map { tab ->
                        ExpressiveTabItem(label = stringResource(tab.titleRes))
                    },
                selectedIndex = selectedTab.ordinal,
                onTabSelected = { index -> selectedTab = LibraryDisplayTab.entries[index] },
                modifier = Modifier.weight(1f),
            )
            if (showSettingsButton) {
                FilledTonalIconButton(
                    onClick = onSettingsClick,
                    shape = CircleShape,
                    colors =
                        IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_outline_settings_24dp),
                        contentDescription = stringResource(R.string.more_library_settings),
                        modifier = Modifier.size(22.dp),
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
                    .padding(top = 4.dp, bottom = 16.dp),
        ) {
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                label = "libraryDisplayTab",
            ) { tab ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    when (tab) {
                        LibraryDisplayTab.Display -> LibraryDisplayTabContent(preferences)
                        LibraryDisplayTab.Badges -> LibraryBadgesTabContent(preferences, libraryController)
                        LibraryDisplayTab.Categories -> LibraryCategoryTabContent(preferences, libraryController)
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryDisplayTabContent(preferences: PreferencesHelper) {
    var displayMode by remember { mutableIntStateOf(preferences.libraryLayout().get()) }

    SheetSectionLabel(text = stringResource(R.string.display))
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        DisplayModeOptions.chunked(2).forEach { rowOptions ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                rowOptions.forEach { option ->
                    DisplayModeCard(
                        option = option,
                        selected = displayMode == option.index,
                        onClick = {
                            displayMode = option.index
                            preferences.libraryLayout().set(option.index)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(14.dp))

    val density = LocalDensity.current
    val widthPx =
        with(density) {
            LocalConfiguration.current.screenWidthDp.dp
                .roundToPx()
        }
    var sliderValue by remember {
        mutableFloatStateOf(((preferences.gridSize().get() + .5f) * 2f).roundToInt().toFloat())
    }
    var portraitColumns by remember { mutableIntStateOf(preferences.portraitColumns().get()) }
    var landscapeColumns by remember { mutableIntStateOf(preferences.landscapeColumns().get()) }
    SheetCardGroup {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.grid_size),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        text = stringResource(R.string._per_row, widthPx.numberOfRowsForValue(sliderValue)),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                FilledTonalButton(
                    onClick = {
                        sliderValue = 3f
                        preferences.gridSize().set((3f / 2f) - .5f)
                    },
                    shape = RoundedCornerShape(18.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 34.dp),
                ) {
                    Text(
                        text = stringResource(R.string.reset),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        SheetCardDivider()
        GridColumnsSliderRow(
            label = stringResource(R.string.portrait_columns),
            value = portraitColumns,
            onValueChange = { portraitColumns = it },
            onValueChangeFinished = { preferences.portraitColumns().set(portraitColumns) },
        )
        SheetCardDivider()
        GridColumnsSliderRow(
            label = stringResource(R.string.landscape_columns),
            value = landscapeColumns,
            onValueChange = { landscapeColumns = it },
            onValueChangeFinished = { preferences.landscapeColumns().set(landscapeColumns) },
        )
    }

    Spacer(modifier = Modifier.height(14.dp))
    SheetSectionLabel(text = stringResource(R.string.display_options))

    var uniformGrid by remember { mutableStateOf(preferences.uniformGrid().get()) }
    var staggeredGrid by remember { mutableStateOf(preferences.useStaggeredGrid().get()) }
    var outlineOnCovers by remember { mutableStateOf(preferences.outlineOnCovers().get()) }

    SheetCardGroup {
        SheetSwitchRow(
            label = stringResource(R.string.uniform_grid_covers),
            checked = uniformGrid,
            onCheckedChange = {
                uniformGrid = it
                preferences.uniformGrid().set(it)
            },
        )
        SheetCardDivider()
        BadgeSwitchRow(
            label = stringResource(R.string.use_staggered_grid).trim(),
            badge = stringResource(R.string.beta),
            checked = staggeredGrid,
            enabled = !uniformGrid,
            onCheckedChange = {
                staggeredGrid = it
                preferences.useStaggeredGrid().set(it)
            },
        )
        SheetCardDivider()
        SheetSwitchRow(
            label = stringResource(R.string.show_outline_around_covers),
            checked = outlineOnCovers,
            onCheckedChange = {
                outlineOnCovers = it
                preferences.outlineOnCovers().set(it)
            },
        )
    }
}

@Composable
private fun DisplayModeCard(
    option: DisplayModeOption,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor by animateColorAsState(
        targetValue =
            if (selected) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "displayModeCardBg",
    )
    val contentColor by animateColorAsState(
        targetValue =
            if (selected) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "displayModeCardFg",
    )
    val iconTint by animateColorAsState(
        targetValue =
            if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "displayModeCardIcon",
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        modifier =
            modifier
                .clip(RoundedCornerShape(16.dp))
                .selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
    ) {
        Box(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
            if (selected) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(end = if (selected) 24.dp else 0.dp),
            ) {
                Icon(
                    imageVector = option.icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(24.dp),
                )
                Text(
                    text = stringResource(option.labelRes),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = contentColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun BadgeSwitchRow(
    label: String,
    badge: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val labelColor by animateColorAsState(
        targetValue =
            if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
            },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "badgeSwitchLabelColor",
    )
    val badgeBgColor by animateColorAsState(
        targetValue =
            if (enabled) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f)
            },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "badgeSwitchBadgeBg",
    )
    val badgeTextColor by animateColorAsState(
        targetValue =
            if (enabled) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
            },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "badgeSwitchBadgeFg",
    )
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    role = Role.Switch,
                    onValueChange = onCheckedChange,
                ).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f).padding(end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = labelColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = badgeBgColor,
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = badgeTextColor,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
        )
    }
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

    SheetSectionLabel(text = stringResource(R.string.unread))
    SheetCardGroup {
        Column(
            modifier = Modifier.padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            unreadLabels.forEachIndexed { index, label ->
                TonalSelectOptionRow(
                    label = label,
                    selected = unreadBadgeType == index,
                    onClick = {
                        unreadBadgeType = index
                        preferences.unreadBadgeType().set(index)
                        libraryController?.presenter?.requestUnreadBadgesUpdate()
                    },
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(14.dp))
    SheetSectionLabel(text = stringResource(R.string.badges))

    SheetCardGroup {
        PrefSwitchRow(
            pref = preferences.hideStartReadingButton(),
            labelRes = R.string.hide_start_reading_button,
        )
        SheetCardDivider()
        PrefSwitchRow(
            pref = preferences.downloadBadge(),
            labelRes = R.string.download_badge,
            onCheckedChange = { libraryController?.presenter?.requestDownloadBadgesUpdate() },
        )
        SheetCardDivider()
        PrefSwitchRow(
            pref = preferences.localBadge(),
            labelRes = R.string.local_badge,
        )
        SheetCardDivider()
        PrefSwitchRow(
            pref = preferences.languageBadge(),
            labelRes = R.string.language_badge,
            onCheckedChange = { libraryController?.presenter?.requestLanguageBadgesUpdate() },
        )
        SheetCardDivider()
        PrefSwitchRow(
            pref = preferences.sourceBadge(),
            labelRes = R.string.source_badge,
        )
        SheetCardDivider()
        PrefSwitchRow(
            pref = preferences.categoryNumberOfItems(),
            labelRes = R.string.show_number_of_items,
        )
    }
}

@Composable
private fun TonalSelectOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bgColor by animateColorAsState(
        targetValue =
            if (selected) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                Color.Transparent
            },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "badgeOptionBg",
    )
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 46.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(bgColor)
                .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color =
                if (selected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

@Composable
private fun LibraryCategoryTabContent(
    preferences: PreferencesHelper,
    libraryController: LibraryController?,
) {
    var showAll by remember { mutableStateOf(preferences.showAllCategories().get()) }
    var categoryShow by remember { mutableStateOf(preferences.showCategoryInTitle().get()) }
    var useCategoryTabs by remember { mutableStateOf(preferences.libraryCategoryTabs().get()) }
    var dynamicToBottom by remember { mutableStateOf(preferences.collapsedDynamicAtBottom().get()) }

    SheetSectionLabel(text = stringResource(R.string.categories))
    SheetCardGroup {
        SheetSwitchRow(
            label = stringResource(R.string.show_category_tabs),
            checked = useCategoryTabs,
            onCheckedChange = {
                useCategoryTabs = it
                preferences.libraryCategoryTabs().set(it)
            },
        )
        SheetCardDivider()
        SheetSwitchRow(
            label = stringResource(R.string.always_show_current_category),
            checked = categoryShow,
            enabled = showAll,
            onCheckedChange = {
                categoryShow = it
                preferences.showCategoryInTitle().set(it)
                libraryController?.showMiniBar()
            },
        )
        SheetCardDivider()
        SheetSwitchRow(
            label = stringResource(R.string.show_all_categories),
            checked = showAll,
            onCheckedChange = {
                showAll = it
                preferences.showAllCategories().set(it)
                libraryController?.presenter?.getLibrary()
            },
        )
        SheetCardDivider()
        SheetSwitchRow(
            label = stringResource(R.string.move_dynamic_to_bottom),
            subtitle = stringResource(R.string.when_grouping_by_sources_tags),
            checked = dynamicToBottom,
            onCheckedChange = {
                dynamicToBottom = it
                preferences.collapsedDynamicAtBottom().set(it)
                libraryController?.presenter?.getLibrary()
            },
        )
        SheetCardDivider()
        PrefSwitchRow(
            pref = preferences.showEmptyCategoriesWhileFiltering(),
            labelRes = R.string.show_categories_while_filtering,
            onCheckedChange = { libraryController?.presenter?.requestFilterUpdate() },
        )
    }

    Spacer(modifier = Modifier.height(14.dp))
    SheetSectionLabel(text = stringResource(R.string.options))

    var showHopper by remember { mutableStateOf(!preferences.hideHopper().get()) }
    var autohideHopper by remember { mutableStateOf(preferences.autohideHopper().get()) }
    var hopperPosition by remember {
        mutableIntStateOf(if (preferences.hopperGravity().get() == 2) 1 else 0)
    }
    var hopperLongPress by remember { mutableIntStateOf(preferences.hopperLongPressAction().get()) }

    SheetCardGroup {
        SheetSwitchRow(
            label = stringResource(R.string.show_category_hopper),
            checked = showHopper,
            onCheckedChange = { enabled ->
                showHopper = enabled
                preferences.hideHopper().set(!enabled)
                libraryController?.hideHopper(!enabled)
                libraryController?.resetHopperY()
            },
        )
        AnimatedVisibility(
            visible = showHopper,
            enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
            exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SheetCardDivider()
                SheetSwitchRow(
                    label = stringResource(R.string.hide_hopper_on_scroll),
                    checked = autohideHopper,
                    onCheckedChange = {
                        autohideHopper = it
                        preferences.autohideHopper().set(it)
                        libraryController?.resetHopperY()
                    },
                )
                SheetCardDivider()
                DropdownPreferenceRow(
                    label = stringResource(R.string.category_hopper_position),
                    entries = stringArrayResource(R.array.hopper_position).toList(),
                    selectedIndex = hopperPosition,
                    onSelect = {
                        hopperPosition = it
                        val gravity = if (it == 1) 2 else 0
                        preferences.hopperGravity().set(gravity)
                        libraryController?.hopperGravity = gravity
                    },
                )
                SheetCardDivider()
                DropdownPreferenceRow(
                    label = stringResource(R.string.category_hopper_long_press),
                    entries = stringArrayResource(R.array.hopper_long_press).toList(),
                    selectedIndex = hopperLongPress,
                    onSelect = {
                        hopperLongPress = it
                        preferences.hopperLongPressAction().set(it)
                    },
                )
            }
        }
    }

    if (libraryController != null) {
        Spacer(modifier = Modifier.height(16.dp))
        FilledTonalButton(
            onClick = { libraryController.showCategoriesController() },
            shape = RoundedCornerShape(22.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(44.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.add_edit_categories),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun DropdownPreferenceRow(
    label: String,
    entries: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable { expanded = true }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                ) {
                    Text(
                        text = entries.getOrNull(selectedIndex).orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = RoundedCornerShape(14.dp),
        ) {
            entries.forEachIndexed { index, entry ->
                val isSelected = index == selectedIndex
                DropdownMenuItem(
                    text = {
                        Text(
                            text = entry,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color =
                                if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                        )
                    },
                    leadingIcon =
                        if (isSelected) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else {
                            { Spacer(modifier = Modifier.size(18.dp)) }
                        },
                    onClick = {
                        expanded = false
                        onSelect(index)
                    },
                )
            }
        }
    }
}

@Composable
private fun GridColumnsSliderRow(
    label: String,
    value: Int,
    onValueChange: (Int) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Text(
                    text =
                        if (value == 0) {
                            stringResource(R.string.columns_auto)
                        } else {
                            stringResource(R.string._per_row, value)
                        },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Slider(
                value = value.toFloat(),
                onValueChange = { onValueChange(it.roundToInt()) },
                onValueChangeFinished = onValueChangeFinished,
                valueRange = 0f..10f,
                steps = 9,
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(
                onClick = {
                    onValueChange(0)
                    onValueChangeFinished()
                },
                enabled = value != 0,
                shape = RoundedCornerShape(18.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier.heightIn(min = 34.dp),
            ) {
                Text(
                    text = stringResource(R.string.columns_auto),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun PrefSwitchRow(
    pref: Preference<Boolean>,
    @StringRes labelRes: Int,
    onCheckedChange: ((Boolean) -> Unit)? = null,
) {
    var checked by remember(pref) { mutableStateOf(pref.get()) }
    SheetSwitchRow(
        label = stringResource(labelRes),
        checked = checked,
        onCheckedChange = {
            checked = it
            pref.set(it)
            onCheckedChange?.invoke(it)
        },
    )
}
