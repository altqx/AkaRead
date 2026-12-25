package app.akaread.ui.setting.compose.appearance

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.presentation.theme.AkaCustomThemeDocument
import app.akaread.presentation.theme.parseHexColor

@Composable
fun CustomThemeItemRow(
    theme: AkaCustomThemeDocument,
    isActiveLight: Boolean,
    isActiveDark: Boolean,
    onApplyLight: () -> Unit,
    onApplyDark: () -> Unit,
    onCopyJson: () -> Unit,
    onShareJson: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lightPrimary = remember(theme.light.primary) { runCatching { parseHexColor(theme.light.primary) }.getOrDefault(Color.Gray) }
    val lightBg = remember(theme.light.background) { runCatching { parseHexColor(theme.light.background) }.getOrDefault(Color.White) }
    val darkPrimary = remember(theme.dark.primary) { runCatching { parseHexColor(theme.dark.primary) }.getOrDefault(Color.Gray) }
    val darkBg = remember(theme.dark.background) { runCatching { parseHexColor(theme.dark.background) }.getOrDefault(Color.Black) }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                SwatchDot(fill = lightBg, border = lightPrimary)
                SwatchDot(fill = lightPrimary, border = lightPrimary)
                SwatchDot(fill = darkBg, border = darkPrimary)
                SwatchDot(fill = darkPrimary, border = darkPrimary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = theme.name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                theme.author?.takeIf { it.isNotBlank() }?.let { author ->
                    Text(
                        text = author,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onCopyJson) {
                Icon(
                    imageVector = Icons.Filled.ContentCopy,
                    contentDescription = stringResource(R.string.sys_custom_theme_export_json),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onShareJson) {
                Icon(
                    imageVector = Icons.Filled.Share,
                    contentDescription = stringResource(R.string.sys_custom_theme_share),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = stringResource(R.string.sys_custom_theme_delete),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = isActiveLight,
                onClick = onApplyLight,
                label = { Text(stringResource(R.string.sys_custom_theme_apply_light)) },
            )
            FilterChip(
                selected = isActiveDark,
                onClick = onApplyDark,
                label = { Text(stringResource(R.string.sys_custom_theme_apply_dark)) },
            )
        }
    }
}

@Composable
private fun SwatchDot(
    fill: Color,
    border: Color,
) {
    Box(
        modifier =
            Modifier
                .size(16.dp)
                .clip(CircleShape)
                .background(fill)
                .border(1.5.dp, border, CircleShape),
    )
}

@Composable
fun ImportThemeJsonDialog(
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sys_custom_theme_import_json)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(stringResource(R.string.sys_custom_theme_paste_hint)) },
                minLines = 5,
                maxLines = 10,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text) },
                enabled = text.isNotBlank(),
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
