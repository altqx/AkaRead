package eu.kanade.tachiyomi.presentation.core.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import eu.kanade.tachiyomi.ui.main.compose.blurBarBackground

@Immutable
data class BulkActionDropdownItem(
    val id: String,
    @StringRes val labelRes: Int,
)

@Immutable
data class BulkActionItem(
    val id: String,
    @DrawableRes val iconRes: Int,
    @StringRes val labelRes: Int,
    val enabled: Boolean = true,
    val isDestructive: Boolean = false,
    val dropdownItems: List<BulkActionDropdownItem> = emptyList(),
)

@Composable
fun BulkActionBar(
    visible: Boolean,
    actions: List<BulkActionItem>,
    onActionClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color? = null,
    blurState: HazeState? = null,
    onDropdownItemClick: (actionId: String, itemId: String) -> Unit = { _, _ -> },
) {
    val barShape = RoundedCornerShape(24.dp)
    AnimatedVisibility(
        visible = visible && actions.isNotEmpty(),
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = modifier,
    ) {
        Surface(
            shape = barShape,
            color = if (blurState != null) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border =
                if (blurState != null) {
                    BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                } else {
                    null
                },
            tonalElevation = if (blurState != null) 0.dp else 6.dp,
            shadowElevation = if (blurState != null) 0.dp else 6.dp,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .clip(barShape)
                    .blurBarBackground(
                        blurState = blurState,
                        tint = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                        blurRadius = 18.dp,
                    ),
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                actions.forEach { item ->
                    val tint =
                        when {
                            !item.enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                            item.isDestructive -> MaterialTheme.colorScheme.error
                            accentColor != null -> accentColor
                            else -> MaterialTheme.colorScheme.onSurface
                        }
                    if (item.dropdownItems.isNotEmpty()) {
                        var expanded by remember(item.id) { mutableStateOf(false) }
                        Box(contentAlignment = Alignment.Center) {
                            IconButton(
                                onClick = { expanded = true },
                                enabled = item.enabled,
                            ) {
                                Icon(
                                    painter = painterResource(item.iconRes),
                                    contentDescription = stringResource(item.labelRes),
                                    tint = tint,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            DropdownMenu(
                                expanded = expanded,
                                onDismissRequest = { expanded = false },
                            ) {
                                item.dropdownItems.forEach { child ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = stringResource(child.labelRes),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        onClick = {
                                            expanded = false
                                            onDropdownItemClick(item.id, child.id)
                                        },
                                    )
                                }
                            }
                        }
                    } else {
                        IconButton(
                            onClick = { onActionClick(item.id) },
                            enabled = item.enabled,
                        ) {
                            Icon(
                                painter = painterResource(item.iconRes),
                                contentDescription = stringResource(item.labelRes),
                                tint = tint,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
