package app.akaread.presentation.core.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected as semanticSelected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import app.akaread.ui.main.compose.LocalBlurBarsEnabled

private val AkaMenuContainerShape = RoundedCornerShape(22.dp)
private val AkaMenuItemShape = RoundedCornerShape(14.dp)
private val AkaMenuItemDefaultContentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)

@Composable
fun AkaDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 4.dp),
    scrollState: ScrollState = rememberScrollState(),
    properties: PopupProperties = PopupProperties(focusable = true),
    content: @Composable ColumnScope.() -> Unit,
) {
    val blurEnabled = LocalBlurBarsEnabled.current
    val containerColor =
        if (blurEnabled) {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        }

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        offset = offset,
        scrollState = scrollState,
        properties = properties,
        shape = AkaMenuContainerShape,
        containerColor = containerColor,
        tonalElevation = 0.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        content = content,
    )
}

@Composable
fun AkaDropdownMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    selected: Boolean = false,
    destructive: Boolean = false,
    contentPadding: PaddingValues = AkaMenuItemDefaultContentPadding,
) {
    val itemBackground =
        if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            Color.Transparent
        }
    val textColor =
        when {
            destructive -> MaterialTheme.colorScheme.error
            selected -> MaterialTheme.colorScheme.onSecondaryContainer
            else -> MaterialTheme.colorScheme.onSurface
        }
    val iconColor =
        when {
            destructive -> MaterialTheme.colorScheme.error
            selected -> MaterialTheme.colorScheme.onSecondaryContainer
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    val textStyle =
        MaterialTheme.typography.labelLarge.copy(
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    val resolvedTrailingIcon: (@Composable () -> Unit)? =
        trailingIcon ?: if (selected) {
            {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else {
            null
        }

    DropdownMenuItem(
        text = { ProvideTextStyle(textStyle) { text() } },
        onClick = onClick,
        modifier =
            modifier
                .padding(horizontal = 6.dp, vertical = 1.dp)
                .clip(AkaMenuItemShape)
                .background(itemBackground)
                .then(
                    if (selected) {
                        Modifier.semantics { semanticSelected = true }
                    } else {
                        Modifier
                    },
                ),
        leadingIcon = leadingIcon,
        trailingIcon = resolvedTrailingIcon,
        enabled = enabled,
        colors =
            MenuDefaults.itemColors(
                textColor = textColor,
                leadingIconColor = iconColor,
                trailingIconColor = iconColor,
            ),
        contentPadding = contentPadding,
    )
}

@Composable
fun AkaDropdownMenuItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    selected: Boolean = false,
    destructive: Boolean = false,
    contentPadding: PaddingValues = AkaMenuItemDefaultContentPadding,
) {
    AkaDropdownMenuItem(
        text = {
            Text(
                text = text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        onClick = onClick,
        modifier = modifier,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        enabled = enabled,
        selected = selected,
        destructive = destructive,
        contentPadding = contentPadding,
    )
}

@Composable
fun AkaDropdownMenuDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier.padding(horizontal = 14.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
    )
}
