package app.akaread.ui.reader.cast

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.akaread.R

@Composable
fun ReaderCastSheetContent(
    state: CastSessionState,
    requiresPrivacyWarning: Boolean,
    onSelectExternalDisplay: (Int) -> Unit,
    onStartWebReceiver: () -> Unit,
    onCopyUrl: (String) -> Unit,
    onStopCasting: () -> Unit,
    onRemoteCommand: (CastRemoteCommand) -> Unit,
    onFitModeChange: (CastFitMode) -> Unit,
    onOrientationChange: (CastOrientation) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showPrivacyConfirm by remember { mutableStateOf(false) }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.couch_cast_sheet_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )

        if (state.mode == CastMode.IDLE) {
            if (state.availableDisplays.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.couch_cast_external_displays),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                state.availableDisplays.forEach { display ->
                    FilledTonalButton(
                        onClick = { onSelectExternalDisplay(display.displayId) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = display.name)
                    }
                }
            } else {
                Text(
                    text = stringResource(R.string.couch_cast_no_external_displays),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Button(
                onClick = {
                    if (requiresPrivacyWarning) {
                        showPrivacyConfirm = true
                    } else {
                        onStartWebReceiver()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = stringResource(R.string.couch_cast_start_web_receiver))
            }
        } else {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text =
                            if (state.mode == CastMode.WEB_RECEIVER) {
                                stringResource(R.string.couch_cast_web_receiver_active)
                            } else {
                                stringResource(
                                    R.string.couch_cast_external_display_active,
                                    state.externalDisplayName.orEmpty(),
                                )
                            },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    state.serverUrl?.let { url ->
                        Text(
                            text = url,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                        )
                        OutlinedButton(onClick = { onCopyUrl(url) }) {
                            Text(text = stringResource(R.string.copy_value))
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = { onRemoteCommand(CastRemoteCommand.PREV_PAGE) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = stringResource(R.string.couch_cast_prev_page))
                }
                FilledTonalButton(
                    onClick = { onRemoteCommand(CastRemoteCommand.NEXT_PAGE) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = stringResource(R.string.couch_cast_next_page))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { onRemoteCommand(CastRemoteCommand.PREV_CHAPTER) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = stringResource(R.string.couch_cast_prev_chapter))
                }
                OutlinedButton(
                    onClick = { onRemoteCommand(CastRemoteCommand.NEXT_CHAPTER) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = stringResource(R.string.couch_cast_next_chapter))
                }
            }

            Text(
                text = stringResource(R.string.couch_cast_fit_mode),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CastFitMode.entries.forEach { mode ->
                    FilterChip(
                        selected = state.config.fitMode == mode,
                        onClick = { onFitModeChange(mode) },
                        label = {
                            Text(
                                text =
                                    when (mode) {
                                        CastFitMode.FIT_SCREEN -> stringResource(R.string.couch_cast_fit_screen)
                                        CastFitMode.FIT_WIDTH -> stringResource(R.string.couch_cast_fit_width)
                                        CastFitMode.FIT_HEIGHT -> stringResource(R.string.couch_cast_fit_height)
                                        CastFitMode.ORIGINAL -> stringResource(R.string.couch_cast_fit_original)
                                    },
                                maxLines = 1,
                            )
                        },
                    )
                }
            }

            Text(
                text = stringResource(R.string.couch_cast_rotation),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CastOrientation.entries.forEach { orientation ->
                    FilterChip(
                        selected = state.config.orientation == orientation,
                        onClick = { onOrientationChange(orientation) },
                        label = { Text(text = "${orientation.degrees}°") },
                    )
                }
            }

            Button(
                onClick = onStopCasting,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = stringResource(R.string.couch_cast_stop))
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
    }

    if (showPrivacyConfirm) {
        AlertDialog(
            onDismissRequest = { showPrivacyConfirm = false },
            title = { Text(text = stringResource(R.string.couch_cast_privacy_warning_title)) },
            text = { Text(text = stringResource(R.string.couch_cast_privacy_warning_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        showPrivacyConfirm = false
                        onStartWebReceiver()
                    },
                ) {
                    Text(text = stringResource(R.string.couch_cast_start_web_receiver))
                }
            },
            dismissButton = {
                TextButton(onClick = { showPrivacyConfirm = false }) {
                    Text(text = stringResource(android.R.string.cancel))
                }
            },
        )
    }
}
