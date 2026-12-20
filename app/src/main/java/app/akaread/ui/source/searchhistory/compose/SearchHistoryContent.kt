package app.akaread.ui.source.searchhistory.compose

import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.presentation.core.components.AkaDropdownMenu
import app.akaread.presentation.core.components.AkaDropdownMenuDivider
import app.akaread.presentation.core.components.AkaDropdownMenuItem
import app.akaread.ui.source.searchhistory.SavedFilter
import app.akaread.ui.source.searchhistory.SearchHistoryEntry

@Composable
fun SearchHistoryContent(
    savedEntries: List<SearchHistoryEntry>,
    recentEntries: List<SearchHistoryEntry>,
    savedCollapsed: Boolean,
    topPadding: Dp,
    bottomPadding: Dp,
    listState: LazyListState,
    onEntryClick: (SearchHistoryEntry) -> Unit,
    onFillClick: (String) -> Unit,
    onTrailingClick: (SearchHistoryEntry) -> Unit,
    onDeleteClick: (SearchHistoryEntry) -> Unit,
    onCopyClick: (SearchHistoryEntry) -> Unit,
    onClearAllClick: () -> Unit,
    onToggleSavedCollapsed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    LaunchedEffect(listState.interactionSource) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                val imm = context.getSystemService(InputMethodManager::class.java)
                imm?.hideSoftInputFromWindow(view.windowToken, 0)
            }
        }
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding),
        modifier = modifier.fillMaxSize(),
    ) {
        if (savedEntries.isNotEmpty()) {
            item(key = "saved_searches_header") {
                SearchHistoryHeader(
                    titleRes = R.string.saved_searches,
                    collapsible = true,
                    collapsed = savedCollapsed,
                    onToggleCollapsed = onToggleSavedCollapsed,
                )
            }
            if (!savedCollapsed) {
                itemsIndexed(
                    items = savedEntries,
                    key = { _, entry -> "saved_${entry.id}" },
                ) { index, entry ->
                    if (index > 0) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                    SearchHistoryRow(
                        entry = entry,
                        isTopOfGroup = index == 0,
                        isBottomOfGroup = index == savedEntries.lastIndex,
                        onEntryClick = { onEntryClick(entry) },
                        onFillClick = { onFillClick(entry.query) },
                        onTrailingClick = { onTrailingClick(entry) },
                        onDeleteClick = { onDeleteClick(entry) },
                        onCopyClick = { onCopyClick(entry) },
                    )
                }
            }
        }
        if (recentEntries.isNotEmpty()) {
            item(key = "recent_searches_header") {
                SearchHistoryHeader(
                    titleRes = R.string.recent_searches,
                    showClearAll = true,
                    onClearAll = onClearAllClick,
                )
            }
            itemsIndexed(
                items = recentEntries,
                key = { _, entry -> "recent_${entry.id}" },
            ) { index, entry ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
                SearchHistoryRow(
                    entry = entry,
                    isTopOfGroup = index == 0,
                    isBottomOfGroup = index == recentEntries.lastIndex,
                    onEntryClick = { onEntryClick(entry) },
                    onFillClick = { onFillClick(entry.query) },
                    onTrailingClick = { onTrailingClick(entry) },
                    onDeleteClick = { onDeleteClick(entry) },
                    onCopyClick = { onCopyClick(entry) },
                )
            }
        }
    }
}

@Composable
private fun SearchHistoryHeader(
    titleRes: Int,
    showClearAll: Boolean = false,
    collapsible: Boolean = false,
    collapsed: Boolean = false,
    onClearAll: () -> Unit = {},
    onToggleCollapsed: () -> Unit = {},
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .then(
                    if (collapsible) {
                        Modifier.clickable(role = Role.Button) { onToggleCollapsed() }
                    } else {
                        Modifier
                    },
                ).padding(start = 20.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier =
                Modifier
                    .weight(1f)
                    .padding(top = 14.dp, bottom = 14.dp),
        )
        if (showClearAll) {
            TextButton(onClick = onClearAll) {
                Text(text = stringResource(R.string.clear_all))
            }
        }
        if (collapsible) {
            Icon(
                imageVector = if (collapsed) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                contentDescription = stringResource(R.string.saved_searches),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 8.dp).size(24.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SearchHistoryRow(
    entry: SearchHistoryEntry,
    isTopOfGroup: Boolean,
    isBottomOfGroup: Boolean,
    onEntryClick: () -> Unit,
    onFillClick: () -> Unit,
    onTrailingClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onCopyClick: () -> Unit,
) {
    var menuExpanded by remember(entry.id) { mutableStateOf(false) }
    val topCorner = if (isTopOfGroup) 12.dp else 3.dp
    val bottomCorner = if (isBottomOfGroup) 12.dp else 3.dp
    val shape =
        RoundedCornerShape(
            topStart = topCorner,
            topEnd = topCorner,
            bottomStart = bottomCorner,
            bottomEnd = bottomCorner,
        )
    val dismissState =
        rememberSwipeToDismissBoxState(
            confirmValueChange = { value ->
                if (value == SwipeToDismissBoxValue.StartToEnd ||
                    value == SwipeToDismissBoxValue.EndToStart
                ) {
                    onDeleteClick()
                    false
                } else {
                    true
                }
            },
        )
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp)
                .clip(shape),
    ) {
        SwipeToDismissBox(
            state = dismissState,
            backgroundContent = {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(colorResource(R.color.material_red_500)),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = stringResource(R.string.remove),
                        tint = Color.White,
                        modifier =
                            Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = 21.dp)
                                .size(24.dp),
                    )
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = stringResource(R.string.remove),
                        tint = Color.White,
                        modifier =
                            Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 21.dp)
                                .size(24.dp),
                    )
                }
            },
        ) {
            Surface(
                shape = shape,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .combinedClickable(
                                    onClick = onEntryClick,
                                    onLongClick = { menuExpanded = true },
                                ).padding(end = 0.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter =
                                painterResource(
                                    if (entry.name != null) {
                                        R.drawable.ic_star_24dp
                                    } else {
                                        R.drawable.ic_history_24dp
                                    },
                                ),
                            contentDescription =
                                stringResource(
                                    if (entry.name != null) R.string.saved_searches else R.string.history,
                                ),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 14.dp).size(24.dp),
                        )
                        Column(
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .padding(start = 14.dp, end = 8.dp),
                        ) {
                            if (entry.name != null || entry.query.isNotBlank()) {
                                Text(
                                    text = entry.name ?: entry.query,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            val filtersText =
                                entry.filters
                                    .takeIf { it.isNotEmpty() }
                                    ?.let {
                                        stringResource(
                                            R.string.parenthesis,
                                            it.joinToString { filter -> filter.filterName },
                                        )
                                    }
                            val summary =
                                if (entry.name != null) {
                                    listOfNotNull(
                                        entry.query.takeIf { query -> query.isNotBlank() },
                                        filtersText,
                                    ).joinToString(" ")
                                } else {
                                    filtersText.orEmpty()
                                }
                            if (summary.isNotBlank()) {
                                Text(
                                    text = summary.italicizeArrowsExcept(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (entry.filters.isEmpty()) {
                            IconButton(
                                onClick = onFillClick,
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_arrow_insert_24dp),
                                    contentDescription = stringResource(R.string.edit_search),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        IconButton(
                            onClick = onTrailingClick,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                painter =
                                    painterResource(
                                        if (entry.name != null) {
                                            R.drawable.ic_edit_24dp
                                        } else {
                                            R.drawable.ic_outline_save_24dp
                                        },
                                    ),
                                contentDescription =
                                    stringResource(
                                        if (entry.name != null) R.string.edit else R.string.save,
                                    ),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    AkaDropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        AkaDropdownMenuItem(
                            text =
                                stringResource(
                                    if (entry.name != null) R.string.edit else R.string.save,
                                ),
                            onClick = {
                                menuExpanded = false
                                onTrailingClick()
                            },
                        )
                        AkaDropdownMenuItem(
                            text = stringResource(R.string.copy_value),
                            onClick = {
                                menuExpanded = false
                                onCopyClick()
                            },
                        )
                        AkaDropdownMenuDivider()
                        AkaDropdownMenuItem(
                            text = stringResource(R.string.remove),
                            destructive = true,
                            onClick = {
                                menuExpanded = false
                                onDeleteClick()
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun String.italicizeArrowsExcept() =
    buildAnnotatedString {
        var index = 0
        while (index < length) {
            val char = this@italicizeArrowsExcept[index]
            if (char == SavedFilter.ASCENDING_ARROW || char == SavedFilter.DESCENDING_ARROW) {
                withStyle(
                    SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Normal),
                ) {
                    append(char.toString())
                }
                index++
            } else {
                val start = index
                while (index < length &&
                    this@italicizeArrowsExcept[index] != SavedFilter.ASCENDING_ARROW &&
                    this@italicizeArrowsExcept[index] != SavedFilter.DESCENDING_ARROW
                ) {
                    index++
                }
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    append(this@italicizeArrowsExcept.substring(start, index))
                }
            }
        }
    }
