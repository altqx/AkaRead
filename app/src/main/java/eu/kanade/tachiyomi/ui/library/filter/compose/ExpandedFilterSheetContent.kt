package eu.kanade.tachiyomi.ui.library.filter.compose

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.presentation.browse.TriStateCheckboxRow
import eu.kanade.tachiyomi.presentation.browse.TriStateFilterState
import eu.kanade.tachiyomi.presentation.core.components.SheetCardDivider
import eu.kanade.tachiyomi.presentation.core.components.SheetCardGroup
import eu.kanade.tachiyomi.presentation.core.components.SheetSectionLabel
import eu.kanade.tachiyomi.ui.library.filter.LibraryFilter
import eu.kanade.tachiyomi.ui.library.filter.TrackerFilterOption

@Composable
fun ExpandedFilterSheetContent(
    filters: List<LibraryFilter>,
    tick: Int,
    onOptionSelected: (LibraryFilter, Int) -> Unit,
    modifier: Modifier = Modifier,
    trackerFilters: List<TrackerFilterOption> = emptyList(),
    onTrackerStateChanged: (Int, TriStateFilterState) -> Unit = { _, _ -> },
) {
    // tick invalidates this list after an activeFilter changed in place on the model.
    LazyColumn(
        modifier =
            modifier
                .fillMaxSize()
                .navigationBarsPadding(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(
            items = filters,
            key = { filter -> System.identityHashCode(filter.tagGroup) },
        ) { filter ->
            ExpandedFilterGroup(
                filter = filter,
                tick = tick,
                onOptionSelected = { index -> onOptionSelected(filter, index) },
            )
        }
        if (trackerFilters.isNotEmpty()) {
            item(key = "per_tracker_filters") {
                TrackerFilterGroup(
                    trackerFilters = trackerFilters,
                    onTrackerStateChanged = onTrackerStateChanged,
                )
            }
        }
    }
}

@Composable
private fun TrackerFilterGroup(
    trackerFilters: List<TrackerFilterOption>,
    onTrackerStateChanged: (Int, TriStateFilterState) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SheetSectionLabel(
            text = stringResource(R.string.trackers),
            modifier = Modifier.padding(bottom = 2.dp),
        )
        SheetCardGroup {
            trackerFilters.forEachIndexed { index, tracker ->
                if (index > 0) {
                    SheetCardDivider()
                }
                TriStateCheckboxRow(
                    label = tracker.name,
                    state = tracker.state,
                    onStateChange = { next -> onTrackerStateChanged(tracker.trackerId, next) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExpandedFilterGroup(
    filter: LibraryFilter,
    @Suppress("UNUSED_PARAMETER") tick: Int,
    onOptionSelected: (Int) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SheetSectionLabel(
            text = filter.headerName,
            modifier = Modifier.padding(bottom = 2.dp),
        )
        SheetCardGroup {
            FlowRow(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val options = listOf(stringResource(R.string.all)) + filter.filters
                options.forEachIndexed { index, label ->
                    val selected = filter.activeFilter == index
                    FilterChip(
                        selected = selected,
                        onClick = { onOptionSelected(index) },
                        shape = RoundedCornerShape(12.dp),
                        label = {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        leadingIcon =
                            if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            } else {
                                null
                            },
                        colors =
                            FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                selectedLeadingIconColor = MaterialTheme.colorScheme.primary,
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        border =
                            if (selected) {
                                null
                            } else {
                                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            },
                    )
                }
            }
        }
    }
}
