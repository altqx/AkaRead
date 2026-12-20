package eu.kanade.tachiyomi.ui.base.controller.compose

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.util.system.getResourceColor
import eu.kanade.tachiyomi.util.view.TagChipColors
import eu.kanade.tachiyomi.widget.TriStateCheckBox

@Composable
fun DialogButtonsRow(
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    confirmText: String,
    modifier: Modifier = Modifier,
    confirmEnabled: Boolean = true,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(
            onClick = onCancel,
            shape = RoundedCornerShape(20.dp),
        ) {
            Text(text = stringResource(android.R.string.cancel))
        }
        Button(
            onClick = onConfirm,
            enabled = confirmEnabled,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.height(40.dp),
        ) {
            Text(text = confirmText)
        }
    }
}

@Composable
fun DialogSpinnerField(
    label: String,
    entries: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    originalIndex: Int? = null,
    originalIcon: Bitmap? = null,
) {
    val context = LocalContext.current
    val blendedAccent =
        remember(context) {
            Color(
                ColorUtils.blendARGB(
                    context.getResourceColor(R.attr.colorPrimary),
                    context.getResourceColor(R.attr.colorOnBackground),
                    0.5f,
                ),
            )
        }
    val slightAccent =
        remember(context) {
            Color(
                ColorUtils.blendARGB(
                    context.getResourceColor(R.attr.colorPrimary),
                    context.getResourceColor(R.attr.colorOnBackground),
                    0.9f,
                ),
            )
        }
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable { expanded = true },
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = entries.getOrNull(selectedIndex).orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    painter = painterResource(R.drawable.ic_expand_more_24dp),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            entries.forEachIndexed { index, entry ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = entry,
                            color =
                                if (index == selectedIndex) {
                                    blendedAccent
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                        )
                    },
                    leadingIcon = {
                        when {
                            index == selectedIndex ->
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = blendedAccent,
                                    modifier = Modifier.size(24.dp),
                                )
                            index == originalIndex && originalIcon != null ->
                                androidx.compose.foundation.Image(
                                    bitmap = originalIcon.asImageBitmap(),
                                    contentDescription = null,
                                    modifier = Modifier.size(24.dp),
                                )
                            index == originalIndex ->
                                Icon(
                                    painter = painterResource(R.drawable.ic_browse_outline_24dp),
                                    contentDescription = null,
                                    tint = slightAccent,
                                    modifier = Modifier.size(24.dp),
                                )
                            else -> Spacer(modifier = Modifier.size(24.dp))
                        }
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
fun TriStateDialogField(
    label: String,
    state: TriStateCheckBox.State,
    onStateChange: (TriStateCheckBox.State) -> Unit,
    modifier: Modifier = Modifier,
) {
    val (iconRes, tint) =
        when (state) {
            TriStateCheckBox.State.CHECKED ->
                R.drawable.ic_check_box_24dp to MaterialTheme.colorScheme.primary
            TriStateCheckBox.State.UNCHECKED ->
                R.drawable.ic_check_box_outline_blank_24dp to MaterialTheme.colorScheme.onSurfaceVariant
            TriStateCheckBox.State.IGNORE ->
                R.drawable.ic_check_box_x_24dp to MaterialTheme.colorScheme.secondary
        }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clickable {
                    onStateChange(
                        when (state) {
                            TriStateCheckBox.State.CHECKED -> TriStateCheckBox.State.IGNORE
                            TriStateCheckBox.State.UNCHECKED -> TriStateCheckBox.State.CHECKED
                            TriStateCheckBox.State.IGNORE -> TriStateCheckBox.State.UNCHECKED
                        },
                    )
                }.padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
fun TagChipItem(
    text: String,
    isCustom: Boolean,
    removable: Boolean,
    colors: TagChipColors,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val background = Color(if (isCustom) colors.customBackground else colors.defaultBackground)
    val foreground = Color(if (isCustom) colors.customForeground else colors.defaultForeground)
    val trailingIcon: @Composable (() -> Unit)? =
        if (removable) {
            {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = null,
                    tint = foreground,
                    modifier =
                        Modifier
                            .size(16.dp)
                            .clickable { onRemove() },
                )
            }
        } else {
            null
        }
    AssistChip(
        onClick = {},
        label = { Text(text = text) },
        trailingIcon = trailingIcon,
        colors =
            AssistChipDefaults.assistChipColors(
                containerColor = background,
                labelColor = foreground,
                trailingIconContentColor = foreground,
            ),
        border = null,
        modifier = modifier,
    )
}

@Composable
fun AddTagChip(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AssistChip(
        onClick = onClick,
        label = { Text(text = stringResource(R.string.add_tag)) },
        colors =
            AssistChipDefaults.assistChipColors(
                containerColor = Color.Transparent,
                labelColor = MaterialTheme.colorScheme.onSurface,
            ),
        modifier = modifier,
    )
}

@Composable
fun TagTextField(
    value: String,
    onValueChange: (String) -> Unit,
    onDone: () -> Unit,
    onFocusLost: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(text = stringResource(R.string.add_tag)) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier =
            modifier
                .focusRequester(focusRequester)
                .onFocusChanged { if (!it.isFocused) onFocusLost() },
    )
}
