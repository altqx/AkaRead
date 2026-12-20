package eu.kanade.tachiyomi.presentation.manga

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.presentation.core.components.HostWindowBlurEffect
import eu.kanade.tachiyomi.ui.main.compose.rememberBlurBarsEnabled

private val ManualIntervalOptions = listOf(0, 1, 2, 3, 4, 7, 10, 14, 21, 28)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReleaseScheduleDialog(
    patternText: String,
    nextUpdateText: String?,
    isOnBreak: Boolean,
    currentFetchInterval: Int,
    onSelectIntervalDays: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val selectedManualDays = if (currentFetchInterval < 0) -currentFetchInterval else 0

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
        icon = {
            Icon(
                imageVector = Icons.Outlined.Event,
                contentDescription = null,
            )
        },
        title = {
            Text(text = stringResource(R.string.release_schedule))
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = patternText,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (!nextUpdateText.isNullOrBlank()) {
                            Text(
                                text = stringResource(R.string.release_schedule_next_check, nextUpdateText),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (isOnBreak) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.release_schedule_on_break),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary,
                                )
                            }
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.release_schedule_custom_interval),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ManualIntervalOptions.forEach { days ->
                        val label =
                            when (days) {
                                0 -> stringResource(R.string.release_schedule_auto)
                                1 -> stringResource(R.string.release_schedule_every_day)
                                else -> stringResource(R.string.release_schedule_every_x_days, days)
                            }
                        FilterChip(
                            selected = selectedManualDays == days,
                            onClick = { onSelectIntervalDays(days) },
                            label = {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            },
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.release_schedule_manual_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(android.R.string.ok))
            }
        },
    )
}
