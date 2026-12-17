package eu.kanade.tachiyomi.ui.recents.options.compose

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.fredporciuncula.flow.preferences.Preference
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.ui.base.controller.compose.DialogSpinnerField
import eu.kanade.tachiyomi.ui.recents.RecentMangaAdapter
import eu.kanade.tachiyomi.ui.recents.RecentsPresenter

private enum class RecentsOptionsTab(
    @StringRes val titleRes: Int,
) {
    General(R.string.general),
    History(R.string.history),
    Updates(R.string.updates),
}

@OptIn(ExperimentalMaterial3Api::class)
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
    val maxHeight = (LocalConfiguration.current.screenHeightDp - 125).dp

    Column(modifier = modifier.fillMaxWidth()) {
        PrimaryTabRow(selectedTabIndex = selectedTab.ordinal) {
            RecentsOptionsTab.entries.forEach { tab ->
                Tab(
                    selected = tab == selectedTab,
                    onClick = { selectedTab = tab },
                    text = { Text(stringResource(tab.titleRes), maxLines = 1) },
                )
            }
        }

        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
        ) {
            when (selectedTab) {
                RecentsOptionsTab.General -> RecentsGeneralTabContent(preferences)
                RecentsOptionsTab.History ->
                    RecentsHistoryTabContent(preferences, presenter, onClearHistoryClick)
                RecentsOptionsTab.Updates -> RecentsUpdatesTabContent(preferences, presenter)
            }
        }
    }
}

@Composable
private fun RecentsGeneralTabContent(preferences: PreferencesHelper) {
    var showDownloads by remember {
        mutableIntStateOf(preferences.showRecentsDownloads().get().ordinal)
    }
    DialogSpinnerField(
        label = stringResource(R.string.show_download_button),
        entries = stringArrayResource(R.array.show_recent_download).toList(),
        selectedIndex = showDownloads,
        onSelect = {
            showDownloads = it
            preferences.showRecentsDownloads().set(RecentMangaAdapter.ShowRecentsDLs.entries[it])
        },
        modifier = Modifier.padding(top = 12.dp),
    )

    PrefSwitchRow(
        pref = preferences.showRecentsRemHistory(),
        labelRes = R.string.show_reset_history_button,
        subtitleRes = R.string.press_and_hold_to_also_reset,
        topMargin = 12,
    )
    PrefSwitchRow(
        pref = preferences.showReadInAllRecents(),
        labelRes = R.string.show_read_chapters_all,
        topMargin = 16,
    )
    PrefSwitchRow(
        pref = preferences.showTitleFirstInRecents(),
        labelRes = R.string.show_title_first,
        topMargin = 16,
    )
    PrefSwitchRow(
        pref = preferences.uniformGrid(),
        labelRes = R.string.uniform_covers,
        subtitleRes = R.string.affects_library_grid,
        topMargin = 16,
    )
    PrefSwitchRow(
        pref = preferences.outlineOnCovers(),
        labelRes = R.string.show_outline_around_covers,
        topMargin = 16,
    )
}

@Composable
private fun RecentsHistoryTabContent(
    preferences: PreferencesHelper,
    presenter: RecentsPresenter,
    onClearHistoryClick: () -> Unit,
) {
    var groupType by remember {
        mutableIntStateOf(preferences.groupChaptersHistory().get().ordinal)
    }
    DialogSpinnerField(
        label = stringResource(R.string.group_chapters_together),
        entries = stringArrayResource(R.array.group_chapters_together).toList(),
        selectedIndex = groupType,
        onSelect = {
            groupType = it
            preferences.groupChaptersHistory().set(RecentsPresenter.GroupType.entries[it])
        },
        modifier = Modifier.padding(top = 16.dp),
    )

    PrefSwitchRow(
        pref = preferences.collapseGroupedHistory(),
        labelRes = R.string.collapse_grouped_chapters,
        topMargin = 16,
    ) {
        presenter.expandedSectionsMap.clear()
    }

    TextButton(
        onClick = onClearHistoryClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(R.string.clear_history))
    }
}

@Composable
private fun RecentsUpdatesTabContent(
    preferences: PreferencesHelper,
    presenter: RecentsPresenter,
) {
    PrefSwitchRow(
        pref = preferences.showUpdatedTime(),
        labelRes = R.string.show_updated_time,
        topMargin = 16,
    )
    PrefSwitchRow(
        pref = preferences.sortFetchedTime(),
        labelRes = R.string.sort_fetched_time,
        topMargin = 16,
    )
    PrefSwitchRow(
        pref = preferences.collapseGroupedUpdates(),
        labelRes = R.string.collapse_grouped_chapters,
        topMargin = 16,
    ) {
        presenter.expandedSectionsMap.clear()
    }
}

@Composable
private fun PrefSwitchRow(
    pref: Preference<Boolean>,
    @StringRes labelRes: Int,
    @StringRes subtitleRes: Int? = null,
    topMargin: Int = 0,
    onCheckedChange: ((Boolean) -> Unit)? = null,
) {
    var checked by remember(pref) { mutableStateOf(pref.get()) }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable {
                    checked = !checked
                    pref.set(checked)
                    onCheckedChange?.invoke(checked)
                }.padding(top = topMargin.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = stringResource(labelRes), style = MaterialTheme.typography.bodyLarge)
            if (subtitleRes != null) {
                Text(
                    text = stringResource(subtitleRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}
