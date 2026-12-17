package eu.kanade.tachiyomi.ui.setting.compose.downloads

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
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

@Composable
internal fun IntListDialog(
    title: String,
    entries: List<String>,
    entryValues: List<Int>,
    selectedValue: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier =
                    Modifier
                        .verticalScroll(rememberScrollState())
                        .heightIn(max = 400.dp),
            ) {
                entries.forEachIndexed { index, entry ->
                    val value = entryValues[index]
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelect(value)
                                    onDismiss()
                                }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = value == selectedValue,
                            onClick = null,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = entry,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
internal fun MultiSelectDialog(
    title: String,
    entries: List<String>,
    entryValues: List<String>,
    selectedValues: Set<String>,
    onConfirm: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by remember(selectedValues) { mutableStateOf(selectedValues) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier =
                    Modifier
                        .verticalScroll(rememberScrollState())
                        .heightIn(max = 400.dp),
            ) {
                entries.forEachIndexed { index, entry ->
                    val value = entryValues[index]
                    val checked = value in selected
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selected =
                                        if (checked) {
                                            selected - value
                                        } else {
                                            selected + value
                                        }
                                }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = null,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = entry,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(selected)
                    onDismiss()
                },
            ) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

private enum class TriStateSelection {
    UNCHECKED,
    CHECKED,
    IGNORE,
    ;

    fun next(): TriStateSelection =
        when (this) {
            UNCHECKED -> CHECKED
            CHECKED -> IGNORE
            IGNORE -> UNCHECKED
        }
}

@Composable
internal fun TriStateCategoriesDialog(
    title: String,
    entries: List<String>,
    entryValues: List<String>,
    includedValues: Set<String>,
    excludedValues: Set<String>,
    allLabel: String,
    onConfirm: (included: Set<String>, excluded: Set<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var states by remember(includedValues, excludedValues) {
        mutableStateOf(
            entryValues.map { value ->
                when (value) {
                    in includedValues -> TriStateSelection.CHECKED
                    in excludedValues -> TriStateSelection.IGNORE
                    else -> TriStateSelection.UNCHECKED
                }
            },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier =
                    Modifier
                        .verticalScroll(rememberScrollState())
                        .heightIn(max = 400.dp),
            ) {
                TriStateDialogRow(
                    label = allLabel,
                    state = if (states.none { it == TriStateSelection.CHECKED }) TriStateSelection.CHECKED else TriStateSelection.UNCHECKED,
                    enabled = false,
                    onClick = null,
                )
                entries.forEachIndexed { index, entry ->
                    TriStateDialogRow(
                        label = entry,
                        state = states[index],
                        enabled = true,
                        onClick = {
                            states =
                                states.toMutableList().apply {
                                    this[index] = this[index].next()
                                }
                        },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val included =
                        states
                            .mapIndexed { index, state -> entryValues[index].takeIf { state == TriStateSelection.CHECKED } }
                            .filterNotNull()
                            .toSet()
                    val excluded =
                        states
                            .mapIndexed { index, state -> entryValues[index].takeIf { state == TriStateSelection.IGNORE } }
                            .filterNotNull()
                            .toSet()
                    onConfirm(included, excluded)
                    onDismiss()
                },
            ) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun TriStateDialogRow(
    label: String,
    state: TriStateSelection,
    enabled: Boolean,
    onClick: (() -> Unit)?,
) {
    val rowModifier =
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 8.dp)
    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val (iconRes, tint) =
            when (state) {
                TriStateSelection.CHECKED ->
                    R.drawable.ic_check_box_24dp to
                        if (enabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                TriStateSelection.UNCHECKED ->
                    R.drawable.ic_check_box_outline_blank_24dp to MaterialTheme.colorScheme.onSurfaceVariant
                TriStateSelection.IGNORE ->
                    R.drawable.ic_check_box_x_24dp to MaterialTheme.colorScheme.secondary
            }
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(24.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color =
                if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                },
        )
    }
}
