package app.akaread.ui.source.browse.compose

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.davidea.flexibleadapter.items.IFlexible
import app.akaread.R
import app.akaread.presentation.browse.SortFilterState
import app.akaread.presentation.browse.TriStateFilterState
import app.akaread.presentation.core.components.AkaDropdownMenu
import app.akaread.presentation.core.components.AkaDropdownMenuItem
import app.akaread.presentation.core.components.SheetCardDivider
import app.akaread.presentation.core.components.SheetCardGroup
import app.akaread.presentation.core.components.SheetDragHandle
import app.akaread.presentation.core.components.SheetSectionLabel
import app.akaread.presentation.core.components.SheetSwitchRow
import eu.kanade.tachiyomi.source.model.Filter
import app.akaread.ui.source.filter.CheckboxItem
import app.akaread.ui.source.filter.GroupItem
import app.akaread.ui.source.filter.HeaderItem
import app.akaread.ui.source.filter.SelectItem
import app.akaread.ui.source.filter.SeparatorItem
import app.akaread.ui.source.filter.SortGroup
import app.akaread.ui.source.filter.SortItem
import app.akaread.ui.source.filter.TextItem
import app.akaread.ui.source.filter.TriStateItem
import kotlinx.coroutines.flow.distinctUntilChanged

private sealed interface FilterBlock {
    data class Group(
        val item: GroupItem,
    ) : FilterBlock

    data class Sort(
        val item: SortGroup,
    ) : FilterBlock

    data class Header(
        val item: HeaderItem,
    ) : FilterBlock

    data object Divider : FilterBlock

    data class LeafRun(
        val items: List<IFlexible<*>>,
    ) : FilterBlock
}

@Composable
fun SourceFilterSheetContent(
    items: List<IFlexible<*>>,
    showSavedSearchesHeader: Boolean,
    onSavedSearchesClicked: () -> Unit,
    modifier: Modifier = Modifier,
    onCanScrollBackwardChange: (Boolean) -> Unit = {},
) {
    var tick by remember(items) { mutableIntStateOf(0) }
    val blocks = remember(items) { buildFilterBlocks(items) }
    var initializedDefaults by remember { mutableStateOf(false) }
    var expandedGroups by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(blocks) {
        if (!initializedDefaults && blocks.isNotEmpty()) {
            initializedDefaults = true
            expandedGroups =
                blocks
                    .mapIndexedNotNull { index, block ->
                        if (block is FilterBlock.Sort) "sort:$index:${block.item.filter.name}" else null
                    }.toSet()
        }
    }
    val bump: () -> Unit = { tick++ }
    val scrollState = rememberScrollState()
    val currentOnCanScrollBackward by rememberUpdatedState(onCanScrollBackwardChange)
    LaunchedEffect(scrollState) {
        snapshotFlow { scrollState.canScrollBackward }
            .distinctUntilChanged()
            .collect { currentOnCanScrollBackward(it) }
    }
    val nestedScrollInterop = rememberNestedScrollInteropConnection()

    Column(
        modifier = modifier.fillMaxWidth(),
    ) {
        SheetDragHandle()

        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .nestedScroll(nestedScrollInterop)
                    .verticalScroll(scrollState)
                    .padding(bottom = 16.dp),
        ) {
            if (showSavedSearchesHeader) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    FilledTonalButton(
                        onClick = onSavedSearchesClicked,
                        shape = RoundedCornerShape(20.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_star_24dp),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.saved_searches),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                blocks.forEachIndexed { blockIndex, block ->
                    when (block) {
                        is FilterBlock.Group -> {
                            val key = "group:$blockIndex:${block.item.filter.name}"
                            val expanded = key in expandedGroups
                            ExpandableFilterCard(
                                title = block.item.filter.name,
                                expanded = expanded,
                                onExpandedChange = { isExpanded ->
                                    expandedGroups =
                                        if (isExpanded) expandedGroups + key else expandedGroups - key
                                },
                                subItems = block.item.subItems,
                                isSortGroup = false,
                                tick = tick,
                                onMutated = bump,
                            )
                        }

                        is FilterBlock.Sort -> {
                            val key = "sort:$blockIndex:${block.item.filter.name}"
                            val expanded = key in expandedGroups
                            ExpandableFilterCard(
                                title = block.item.filter.name,
                                expanded = expanded,
                                onExpandedChange = { isExpanded ->
                                    expandedGroups =
                                        if (isExpanded) expandedGroups + key else expandedGroups - key
                                },
                                subItems = block.item.subItems,
                                isSortGroup = true,
                                tick = tick,
                                onMutated = bump,
                            )
                        }

                        is FilterBlock.Header -> {
                            SheetSectionLabel(
                                text = block.item.filter.name,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }

                        FilterBlock.Divider -> {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                            )
                        }

                        is FilterBlock.LeafRun -> {
                            SheetCardGroup {
                                block.items.forEachIndexed { index, leaf ->
                                    if (index > 0) {
                                        SheetCardDivider()
                                    }
                                    SourceFilterLeafItem(
                                        item = leaf,
                                        tick = tick,
                                        onMutated = bump,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun buildFilterBlocks(items: List<IFlexible<*>>): List<FilterBlock> {
    val result = mutableListOf<FilterBlock>()
    val pendingLeaves = mutableListOf<IFlexible<*>>()

    fun flushLeaves() {
        if (pendingLeaves.isNotEmpty()) {
            result += FilterBlock.LeafRun(pendingLeaves.toList())
            pendingLeaves.clear()
        }
    }

    items.forEach { item ->
        when (item) {
            is GroupItem -> {
                flushLeaves()
                result += FilterBlock.Group(item)
            }
            is SortGroup -> {
                flushLeaves()
                result += FilterBlock.Sort(item)
            }
            is HeaderItem -> {
                flushLeaves()
                result += FilterBlock.Header(item)
            }
            is SeparatorItem -> {
                flushLeaves()
                result += FilterBlock.Divider
            }
            else -> pendingLeaves += item
        }
    }
    flushLeaves()
    return result
}

@Composable
private fun ExpandableFilterCard(
    title: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    subItems: List<IFlexible<*>>,
    isSortGroup: Boolean,
    tick: Int,
    onMutated: () -> Unit,
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "filterGroupChevron",
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { onExpandedChange(!expanded) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp).rotate(chevronRotation),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = if (isSortGroup) 8.dp else 4.dp),
                ) {
                    SheetCardDivider()
                    if (isSortGroup) {
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                    subItems.forEachIndexed { index, subItem ->
                        val prevIsDivider = index > 0 && subItems[index - 1] is SeparatorItem
                        if (!isSortGroup && index > 0 && !prevIsDivider && subItem !is SeparatorItem) {
                            SheetCardDivider()
                        }
                        SourceFilterLeafItem(
                            item = subItem,
                            tick = tick,
                            onMutated = onMutated,
                            sortIndex = if (isSortGroup) index else null,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceFilterLeafItem(
    item: IFlexible<*>,
    tick: Int,
    onMutated: () -> Unit,
    sortIndex: Int? = null,
) {
    // Reading tick prevents skipped children after in-place filter state mutation.
    when (item) {
        is HeaderItem ->
            Text(
                text = item.filter.name,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )

        is SeparatorItem -> SheetCardDivider()

        is CheckboxItem -> {
            val checked = remember(tick, item) { item.filter.state }
            SheetSwitchRow(
                label = item.filter.name,
                checked = checked,
                onCheckedChange = { next ->
                    item.filter.state = next
                    onMutated()
                },
            )
        }

        is TriStateItem -> {
            val state = remember(tick, item) { TriStateFilterState.fromRawValue(item.filter.state) }
            SourceFilterTriStateRow(
                label = item.filter.name,
                state = state,
                onStateChange = { next ->
                    item.filter.state = next.rawValue
                    onMutated()
                },
            )
        }

        is TextItem -> {
            val text = remember(tick, item) { item.filter.state }
            OutlinedTextField(
                value = text,
                onValueChange = { value ->
                    item.filter.state = value
                    onMutated()
                },
                label = { Text(item.filter.name) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }

        is SelectItem -> SourceFilterSelectRow(filter = item.filter, tick = tick, onMutated = onMutated)

        is SortItem -> {
            val sortFilter = item.group.filter
            val index = sortIndex ?: sortFilter.values.indexOf(item.name)
            val sortState =
                remember(tick, item, index) {
                    when (sortFilter.state) {
                        Filter.Sort.Selection(index, false) -> SortFilterState.DESCENDING
                        Filter.Sort.Selection(index, true) -> SortFilterState.ASCENDING
                        else -> SortFilterState.NONE
                    }
                }
            SourceFilterSortRow(
                label = item.name,
                state = sortState,
                onStateChange = { next ->
                    sortFilter.state = Filter.Sort.Selection(index, next == SortFilterState.ASCENDING)
                    onMutated()
                },
            )
        }

        else -> Unit
    }
}

@Composable
private fun SourceFilterTriStateRow(
    label: String,
    state: TriStateFilterState,
    onStateChange: (TriStateFilterState) -> Unit,
) {
    val boxShape = RoundedCornerShape(8.dp)
    val boxColor by animateColorAsState(
        targetValue =
            when (state) {
                TriStateFilterState.INCLUDE -> MaterialTheme.colorScheme.primary
                TriStateFilterState.EXCLUDE -> MaterialTheme.colorScheme.errorContainer
                TriStateFilterState.IGNORE -> Color.Transparent
            },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "triStateBg",
    )
    val borderColor by animateColorAsState(
        targetValue =
            when (state) {
                TriStateFilterState.INCLUDE -> MaterialTheme.colorScheme.primary
                TriStateFilterState.EXCLUDE -> MaterialTheme.colorScheme.error
                TriStateFilterState.IGNORE -> MaterialTheme.colorScheme.outline
            },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "triStateBorder",
    )

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Checkbox) { onStateChange(state.next()) }
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(24.dp)
                    .clip(boxShape)
                    .background(boxColor)
                    .border(width = 1.5.dp, color = borderColor, shape = boxShape),
        ) {
            when (state) {
                TriStateFilterState.INCLUDE ->
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                TriStateFilterState.EXCLUDE ->
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(16.dp),
                    )
                TriStateFilterState.IGNORE -> Unit
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (state == TriStateFilterState.IGNORE) FontWeight.Normal else FontWeight.Medium,
            color =
                if (state == TriStateFilterState.EXCLUDE) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SourceFilterSelectRow(
    filter: Filter.Select<*>,
    tick: Int,
    onMutated: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedIndex = remember(tick, filter) { filter.state }
    val selected =
        filter.values
            .getOrNull(selectedIndex)
            ?.toString()
            .orEmpty()

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.DropdownList) { expanded = true }
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = filter.name,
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
                        text = selected,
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
            AkaDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                filter.values.forEachIndexed { index, value ->
                    AkaDropdownMenuItem(
                        text = value.toString(),
                        selected = index == selectedIndex,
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

@Composable
private fun SourceFilterSortRow(
    label: String,
    state: SortFilterState,
    onStateChange: (SortFilterState) -> Unit,
) {
    val isActive = state != SortFilterState.NONE
    val containerColor by animateColorAsState(
        targetValue =
            if (isActive) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                Color.Transparent
            },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "sortRowBg",
    )

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(containerColor)
                .clickable(role = Role.Button) { onStateChange(state.nextOnClick()) }
                .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
            color =
                if (isActive) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (isActive) {
            Icon(
                imageVector =
                    if (state == SortFilterState.ASCENDING) {
                        Icons.Rounded.ArrowUpward
                    } else {
                        Icons.Rounded.ArrowDownward
                    },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
