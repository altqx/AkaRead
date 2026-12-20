package app.akaread.ui.recents.options.compose

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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
import app.akaread.ui.recents.RecentMangaAdapter
import app.akaread.ui.recents.RecentsPresenter

private enum class RecentsOptionsTab(
    @StringRes val titleRes: Int,
) {
    General(R.string.general),
    History(R.string.history),
    Updates(R.string.updates),
}

@Composable
fun RecentsOptionsSheetContent(
    preferences: PreferencesHelper,
    presenter: RecentsPresenter,
    startingTabIndex: Int,
    onClearHistoryClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedTab by remember {
        mutableStateOf(RecentsOptionsTab.entries[startingTabIndex.coerceIn(0, 2)])
    }
    val maxHeight = (LocalConfiguration.current.screenHeightDp - 140).dp
    val tabs =
        RecentsOptionsTab.entries.map { tab ->
            ExpressiveTabItem(label = stringResource(tab.titleRes))
        }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
    ) {
        SheetDragHandle()

        ExpressiveSegmentedTabRow(
            tabs = tabs,
            selectedIndex = selectedTab.ordinal,
            onTabSelected = { index -> selectedTab = RecentsOptionsTab.entries[index] },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )

        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .verticalScroll(rememberScrollState())
                    .padding(top = 6.dp, bottom = 16.dp),
        ) {
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    fadeIn(tween(150)) togetherWith fadeOut(tween(100))
                },
                label = "recentsOptionsTab",
            ) { tab ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    when (tab) {
                        RecentsOptionsTab.General -> RecentsGeneralTabContent(preferences)
                        RecentsOptionsTab.History ->
                            RecentsHistoryTabContent(preferences, presenter, onClearHistoryClick)
                        RecentsOptionsTab.Updates -> RecentsUpdatesTabContent(preferences, presenter)
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentsGeneralTabContent(preferences: PreferencesHelper) {
    val showDownloadsPref = preferences.showRecentsDownloads()
    val showDownloads by showDownloadsPref.asFlow().collectAsState(initial = showDownloadsPref.get())
    val showDownloadsEntries = stringArrayResource(R.array.show_recent_download).toList()

    SheetSectionLabel(text = stringResource(R.string.display))
    SheetCardGroup {
        SheetDropdownRow(
            label = stringResource(R.string.show_download_button),
            entries = showDownloadsEntries,
            selectedIndex = showDownloads.ordinal,
            onSelect = {
                showDownloadsPref.set(RecentMangaAdapter.ShowRecentsDLs.entries[it])
            },
        )
        SheetCardDivider()
        PrefSwitchRow(
            pref = preferences.showRecentsRemHistory(),
            labelRes = R.string.show_reset_history_button,
            subtitleRes = R.string.press_and_hold_to_also_reset,
        )
        SheetCardDivider()
        PrefSwitchRow(
            pref = preferences.showReadInAllRecents(),
            labelRes = R.string.show_read_chapters_all,
        )
        SheetCardDivider()
        PrefSwitchRow(
            pref = preferences.showTitleFirstInRecents(),
            labelRes = R.string.show_title_first,
        )
        SheetCardDivider()
        PrefSwitchRow(
            pref = preferences.showChapterThumbnailsInRecents(),
            labelRes = R.string.show_chapter_thumbnails_recents,
            subtitleRes = R.string.show_chapter_thumbnails_summary,
        )
    }

    Spacer(modifier = Modifier.height(12.dp))

    SheetSectionLabel(text = stringResource(R.string.appearance))
    SheetCardGroup {
        PrefSwitchRow(
            pref = preferences.uniformGrid(),
            labelRes = R.string.uniform_covers,
            subtitleRes = R.string.affects_library_grid,
        )
        SheetCardDivider()
        PrefSwitchRow(
            pref = preferences.outlineOnCovers(),
            labelRes = R.string.show_outline_around_covers,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecentsHistoryTabContent(
    preferences: PreferencesHelper,
    presenter: RecentsPresenter,
    onClearHistoryClick: () -> Unit,
) {
    val groupTypePref = preferences.groupChaptersHistory()
    val groupType by groupTypePref.asFlow().collectAsState(initial = groupTypePref.get())
    val groupEntries = stringArrayResource(R.array.group_chapters_together).toList()

    SheetSectionLabel(text = stringResource(R.string.options))
    SheetCardGroup {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Text(
                text = stringResource(R.string.group_chapters_together),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                groupEntries.forEachIndexed { index, entry ->
                    val isSelected = index == groupType.ordinal
                    val containerColor by animateColorAsState(
                        targetValue =
                            if (isSelected) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "groupPillBg",
                    )
                    val contentColor by animateColorAsState(
                        targetValue =
                            if (isSelected) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "groupPillFg",
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = containerColor,
                        contentColor = contentColor,
                        modifier =
                            Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .semantics { selected = isSelected }
                                .clickable(role = Role.RadioButton) {
                                    groupTypePref.set(RecentsPresenter.GroupType.entries[index])
                                },
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Text(
                                text = entry,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
        SheetCardDivider()
        PrefSwitchRow(
            pref = preferences.collapseGroupedHistory(),
            labelRes = R.string.collapse_grouped_chapters,
        ) {
            presenter.expandedSectionsMap.clear()
        }
    }

    Spacer(modifier = Modifier.height(14.dp))

    FilledTonalButton(
        onClick = onClearHistoryClick,
        shape = RoundedCornerShape(22.dp),
        colors =
            ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(46.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.DeleteOutline,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.clear_history),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun RecentsUpdatesTabContent(
    preferences: PreferencesHelper,
    presenter: RecentsPresenter,
) {
    SheetSectionLabel(text = stringResource(R.string.options))
    SheetCardGroup {
        PrefSwitchRow(
            pref = preferences.showUpdatedTime(),
            labelRes = R.string.show_updated_time,
        )
        SheetCardDivider()
        PrefSwitchRow(
            pref = preferences.sortFetchedTime(),
            labelRes = R.string.sort_fetched_time,
        )
        SheetCardDivider()
        PrefSwitchRow(
            pref = preferences.collapseGroupedUpdates(),
            labelRes = R.string.collapse_grouped_chapters,
        ) {
            presenter.expandedSectionsMap.clear()
        }
    }
}

@Composable
private fun SheetDropdownRow(
    label: String,
    entries: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedText = entries.getOrNull(selectedIndex).orEmpty()

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.DropdownList) { expanded = true }
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        Box {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                ) {
                    Text(
                        text = selectedText,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                shape = RoundedCornerShape(16.dp),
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
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                            )
                        },
                        trailingIcon =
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
                                null
                            },
                        modifier =
                            if (isSelected) {
                                Modifier.background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
                            } else {
                                Modifier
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
}

@Composable
private fun PrefSwitchRow(
    pref: Preference<Boolean>,
    @StringRes labelRes: Int,
    @StringRes subtitleRes: Int? = null,
    onCheckedChange: ((Boolean) -> Unit)? = null,
) {
    val checked by pref.asFlow().collectAsState(initial = pref.get())
    SheetSwitchRow(
        label = stringResource(labelRes),
        subtitle = subtitleRes?.let { stringResource(it) },
        checked = checked,
        onCheckedChange = { next ->
            pref.set(next)
            onCheckedChange?.invoke(next)
        },
    )
}
