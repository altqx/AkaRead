package eu.kanade.tachiyomi.ui.setting.compose.downloads

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.presentation.core.components.HostWindowBlurEffect
import eu.kanade.tachiyomi.ui.main.compose.rememberBlurBarsEnabled

@Composable
internal fun IntListDialog(
    title: String,
    entries: List<String>,
    entryValues: List<Int>,
    selectedValue: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    HostWindowBlurEffect()
    val blurEnabled = rememberBlurBarsEnabled()
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor =
            if (blurEnabled) {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                entries.forEachIndexed { index, entry ->
                    val value = entryValues[index]
                    val selected = value == selectedValue
                    val rowShape = RoundedCornerShape(14.dp)
                    Surface(
                        shape = rowShape,
                        color =
                            if (selected) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                Color.Transparent
                            },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(rowShape)
                                    .clickable(role = Role.RadioButton) {
                                        onSelect(value)
                                        onDismiss()
                                    }.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = null,
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = entry,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color =
                                    if (selected) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                modifier = Modifier.weight(1f),
                            )
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(20.dp),
            ) {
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

    HostWindowBlurEffect()
    val blurEnabled = rememberBlurBarsEnabled()
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor =
            if (blurEnabled) {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                entries.forEachIndexed { index, entry ->
                    val value = entryValues[index]
                    val checked = value in selected
                    val rowShape = RoundedCornerShape(14.dp)
                    Surface(
                        shape = rowShape,
                        color =
                            if (checked) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                Color.Transparent
                            },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(rowShape)
                                    .clickable(role = Role.Checkbox) {
                                        selected =
                                            if (checked) {
                                                selected - value
                                            } else {
                                                selected + value
                                            }
                                    }.padding(horizontal = 12.dp, vertical = 10.dp),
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
                                fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                                color =
                                    if (checked) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(selected)
                    onDismiss()
                },
                shape = RoundedCornerShape(20.dp),
            ) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(20.dp),
            ) {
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

    HostWindowBlurEffect()
    val blurEnabled = rememberBlurBarsEnabled()
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor =
            if (blurEnabled) {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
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
            Button(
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
                shape = RoundedCornerShape(20.dp),
            ) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(20.dp),
            ) {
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
    val rowShape = RoundedCornerShape(14.dp)
    val containerColor =
        when {
            !enabled -> Color.Transparent
            state == TriStateSelection.CHECKED -> MaterialTheme.colorScheme.secondaryContainer
            state == TriStateSelection.IGNORE -> MaterialTheme.colorScheme.surfaceContainerHighest
            else -> Color.Transparent
        }
    val textColor =
        when {
            !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            state == TriStateSelection.CHECKED -> MaterialTheme.colorScheme.onSecondaryContainer
            else -> MaterialTheme.colorScheme.onSurface
        }
    val fontWeight =
        if (enabled && state != TriStateSelection.UNCHECKED) {
            FontWeight.SemiBold
        } else {
            FontWeight.Normal
        }

    Surface(
        shape = rowShape,
        color = containerColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(rowShape)
                    .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val (iconRes, tint) =
                when (state) {
                    TriStateSelection.CHECKED ->
                        R.drawable.ic_check_box_24dp to
                            if (enabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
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
                fontWeight = fontWeight,
                color = textColor,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
