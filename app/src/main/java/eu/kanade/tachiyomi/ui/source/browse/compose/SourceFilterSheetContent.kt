package eu.kanade.tachiyomi.ui.source.browse.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.davidea.flexibleadapter.items.IFlexible
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.presentation.browse.FilterCheckboxRow
import eu.kanade.tachiyomi.presentation.browse.FilterGroupHeader
import eu.kanade.tachiyomi.presentation.browse.FilterSortRow
import eu.kanade.tachiyomi.presentation.browse.FilterTextFieldRow
import eu.kanade.tachiyomi.presentation.browse.SortFilterState
import eu.kanade.tachiyomi.presentation.browse.TriStateCheckboxRow
import eu.kanade.tachiyomi.presentation.browse.TriStateFilterState
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.ui.source.filter.CheckboxItem
import eu.kanade.tachiyomi.ui.source.filter.GroupItem
import eu.kanade.tachiyomi.ui.source.filter.HeaderItem
import eu.kanade.tachiyomi.ui.source.filter.SelectItem
import eu.kanade.tachiyomi.ui.source.filter.SeparatorItem
import eu.kanade.tachiyomi.ui.source.filter.SortGroup
import eu.kanade.tachiyomi.ui.source.filter.SortItem
import eu.kanade.tachiyomi.ui.source.filter.TextItem
import eu.kanade.tachiyomi.ui.source.filter.TriStateItem

@Composable
fun SourceFilterSheetContent(
    items: List<IFlexible<*>>,
    showSavedSearchesHeader: Boolean,
    onSavedSearchesClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var tick by remember(items) { mutableIntStateOf(0) }
    var expandedGroups by remember {
        mutableStateOf(
            items
                .filterIsInstance<SortGroup>()
                .map { "sort:${it.filter.name}" }
                .toSet(),
        )
    }
    val bump: () -> Unit = { tick++ }
    val nestedScrollInterop = rememberNestedScrollInteropConnection()

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .nestedScroll(nestedScrollInterop)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 12.dp),
    ) {
        if (showSavedSearchesHeader) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onSavedSearchesClicked) {
                    Icon(
                        painter = painterResource(R.drawable.ic_star_24dp),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.saved_searches))
                }
            }
        }
        items.forEach { item ->
            when (item) {
                is GroupItem -> {
                    val key = "group:${item.filter.name}"
                    val expanded = key in expandedGroups
                    FilterGroupHeader(
                        title = item.filter.name,
                        expanded = expanded,
                        onExpandedChange = { isExpanded ->
                            expandedGroups =
                                if (isExpanded) expandedGroups + key else expandedGroups - key
                        },
                    )
                    if (expanded) {
                        item.subItems.forEach { subItem ->
                            SourceFilterLeafItem(item = subItem, tick = tick, onMutated = bump)
                        }
                    }
                }

                is SortGroup -> {
                    val key = "sort:${item.filter.name}"
                    val expanded = key in expandedGroups
                    FilterGroupHeader(
                        title = item.filter.name,
                        expanded = expanded,
                        onExpandedChange = { isExpanded ->
                            expandedGroups =
                                if (isExpanded) expandedGroups + key else expandedGroups - key
                        },
                    )
                    if (expanded) {
                        item.subItems.forEach { subItem ->
                            SourceFilterLeafItem(item = subItem, tick = tick, onMutated = bump)
                        }
                    }
                }

                else -> SourceFilterLeafItem(item = item, tick = tick, onMutated = bump)
            }
        }
    }
}

@Composable
private fun SourceFilterLeafItem(
    item: IFlexible<*>,
    tick: Int,
    onMutated: () -> Unit,
) {
    // tick only invalidates skipped children after a filter state changed in place;
    // the leaf rows below read the (mutated) filter state directly.
    when (item) {
        is HeaderItem -> FilterGroupHeader(title = item.filter.name)

        is SeparatorItem ->
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )

        is CheckboxItem ->
            FilterCheckboxRow(
                label = item.filter.name,
                checked = item.filter.state,
                onCheckedChange = { checked ->
                    item.filter.state = checked
                    onMutated()
                },
            )

        is TriStateItem ->
            TriStateCheckboxRow(
                label = item.filter.name,
                state = TriStateFilterState.fromRawValue(item.filter.state),
                onStateChange = { state ->
                    item.filter.state = state.rawValue
                    onMutated()
                },
            )

        is TextItem -> {
            var text by remember(item.filter) { mutableStateOf(item.filter.state) }
            FilterTextFieldRow(
                label = item.filter.name,
                value = text,
                onValueChange = { value ->
                    text = value
                    item.filter.state = value
                },
            )
        }

        is SelectItem -> SourceFilterSelectRow(filter = item.filter, onMutated = onMutated)

        is SortItem -> {
            val sortFilter = item.group.filter
            val index = sortFilter.values.indexOf(item.name)
            val sortState: SortFilterState =
                when (sortFilter.state) {
                    Filter.Sort.Selection(index, false) -> SortFilterState.DESCENDING
                    Filter.Sort.Selection(index, true) -> SortFilterState.ASCENDING
                    else -> SortFilterState.NONE
                }
            FilterSortRow(
                label = item.name,
                state = sortState,
                onStateChange = { state ->
                    sortFilter.state = Filter.Sort.Selection(index, state == SortFilterState.ASCENDING)
                    onMutated()
                },
            )
        }

        else -> Unit
    }
}

@Composable
private fun SourceFilterSelectRow(
    filter: Filter.Select<*>,
    onMutated: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selected =
        filter.values
            .getOrNull(filter.state)
            ?.toString()
            .orEmpty()
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable { expanded = true }
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "${filter.name}: ",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Box {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = selected,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Icon(
                    imageVector = Icons.Filled.ArrowDropDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                filter.values.forEachIndexed { index, value ->
                    DropdownMenuItem(
                        text = { Text(text = value.toString()) },
                        onClick = {
                            filter.state = index
                            expanded = false
                            onMutated()
                        },
                    )
                }
            }
        }
    }
}
