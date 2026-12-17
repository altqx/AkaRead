package eu.kanade.tachiyomi.presentation.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

enum class TriStateFilterState(
    val rawValue: Int,
) {
    IGNORE(0),
    INCLUDE(1),
    EXCLUDE(2),
    ;

    fun next(): TriStateFilterState = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromRawValue(rawValue: Int): TriStateFilterState = entries.firstOrNull { it.rawValue == rawValue } ?: IGNORE
    }
}

enum class SortFilterState {
    NONE,
    ASCENDING,
    DESCENDING,
    ;

    fun nextOnClick(): SortFilterState = if (this == DESCENDING) ASCENDING else DESCENDING
}

@Composable
fun TriStateCheckboxRow(
    label: String,
    state: TriStateFilterState,
    onStateChange: (TriStateFilterState) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clickable(enabled = enabled, role = Role.Checkbox) {
                    onStateChange(state.next())
                }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TriStateBox(state = state, enabled = enabled)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TriStateBox(
    state: TriStateFilterState,
    enabled: Boolean,
) {
    val shape = RoundedCornerShape(4.dp)
    val borderColor =
        when (state) {
            TriStateFilterState.INCLUDE -> MaterialTheme.colorScheme.primary
            TriStateFilterState.EXCLUDE -> MaterialTheme.colorScheme.secondary
            TriStateFilterState.IGNORE -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    val backgroundColor =
        when (state) {
            TriStateFilterState.INCLUDE -> MaterialTheme.colorScheme.primary
            TriStateFilterState.EXCLUDE -> MaterialTheme.colorScheme.secondaryContainer
            TriStateFilterState.IGNORE -> MaterialTheme.colorScheme.surface
        }
    Box(
        modifier =
            Modifier
                .size(20.dp)
                .clip(shape)
                .background(backgroundColor)
                .border(2.dp, borderColor, shape),
        contentAlignment = Alignment.Center,
    ) {
        when (state) {
            TriStateFilterState.INCLUDE ->
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = if (enabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.38f),
                    modifier = Modifier.size(16.dp),
                )
            TriStateFilterState.EXCLUDE ->
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = null,
                    tint =
                        if (enabled) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer.copy(
                                alpha = 0.38f,
                            )
                        },
                    modifier = Modifier.size(16.dp),
                )
            TriStateFilterState.IGNORE -> Unit
        }
    }
}

@Composable
fun FilterCheckboxRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clickable(enabled = enabled, role = Role.Checkbox) {
                    onCheckedChange(!checked)
                }.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun FilterGroupHeader(
    title: String,
    modifier: Modifier = Modifier,
    expanded: Boolean? = null,
    onExpandedChange: ((Boolean) -> Unit)? = null,
) {
    val clickableModifier =
        if (expanded != null && onExpandedChange != null) {
            Modifier.clickable(role = Role.Button) { onExpandedChange(!expanded) }
        } else {
            Modifier
        }
    Row(
        modifier = modifier.fillMaxWidth().then(clickableModifier).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (expanded != null) {
            Icon(
                imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun FilterTextFieldRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
    )
}

@Composable
fun FilterSortRow(
    label: String,
    state: SortFilterState,
    onStateChange: (SortFilterState) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clickable(enabled = enabled, role = Role.Button) {
                    onStateChange(state.nextOnClick())
                }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (state == SortFilterState.NONE) {
            Spacer(modifier = Modifier.size(20.dp))
        } else {
            Icon(
                imageVector = if (state == SortFilterState.ASCENDING) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
