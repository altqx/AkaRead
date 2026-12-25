package app.akaread.crash.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.akaread.R

@Composable
fun CrashScreen(
    subtitle: String,
    stackTrace: String,
    startPadding: Dp,
    topPadding: Dp,
    endPadding: Dp,
    bottomPadding: Dp,
    onCopyClick: () -> Unit,
    onShareClick: () -> Unit,
    onRestartClick: () -> Unit,
    onRestartWithoutExtensionsClick: () -> Unit = {},
    suggestSafeMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(start = startPadding, top = topPadding, end = endPadding),
        ) {
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(
                            start = 24.dp,
                            top = 32.dp,
                            end = 24.dp,
                            bottom = 16.dp,
                        ),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_bug_report_24dp),
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.crash_screen_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(16.dp))
                SelectionContainer {
                    Text(
                        text = stackTrace,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        softWrap = false,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .background(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = MaterialTheme.shapes.small,
                                ).horizontalScroll(rememberScrollState())
                                .padding(12.dp),
                    )
                }
            }
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 24.dp,
                            top = 16.dp,
                            end = 24.dp,
                            bottom = bottomPadding + 24.dp,
                        ),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onCopyClick,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(text = stringResource(R.string.copy_value))
                    }
                    Button(
                        onClick = onShareClick,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(text = stringResource(R.string.share_crash_logs))
                    }
                }
                OutlinedButton(
                    onClick = onRestartClick,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                ) {
                    Text(text = stringResource(R.string.crash_screen_restart_application))
                }
                if (suggestSafeMode) {
                    FilledTonalButton(
                        onClick = onRestartWithoutExtensionsClick,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                    ) {
                        Text(text = stringResource(R.string.couch_safe_mode_restart_without_extensions))
                    }
                } else {
                    OutlinedButton(
                        onClick = onRestartWithoutExtensionsClick,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                    ) {
                        Text(text = stringResource(R.string.couch_safe_mode_restart_without_extensions))
                    }
                }
            }
        }
    }
}
