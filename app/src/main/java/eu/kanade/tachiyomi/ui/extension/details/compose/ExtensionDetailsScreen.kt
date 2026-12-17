package eu.kanade.tachiyomi.ui.extension.details.compose

import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import eu.kanade.tachiyomi.R

@Composable
fun ExtensionDetailsScreen(
    headerState: ExtensionDetailsHeaderUiState?,
    showHeader: Boolean,
    showUninstallDialog: Boolean,
    prefsView: android.view.View,
    topPadding: Dp,
    bottomPadding: Dp,
    onUninstallClick: () -> Unit,
    onUninstallConfirm: () -> Unit,
    onUninstallDismiss: () -> Unit,
    onAppInfoClick: () -> Unit,
    onWebViewClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (showHeader && headerState != null) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(top = topPadding),
                ) {
                    ExtensionDetailsHeader(
                        state = headerState,
                        onUninstallClick = onUninstallClick,
                        onAppInfoClick = onAppInfoClick,
                        onWebViewClick = onWebViewClick,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
            AndroidView(
                factory = { prefsView },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(
                            top = if (showHeader) 0.dp else topPadding,
                            bottom = bottomPadding,
                        ),
            )
        }
    }

    if (showUninstallDialog && headerState != null) {
        AlertDialog(
            onDismissRequest = onUninstallDismiss,
            title = { Text(text = headerState.name) },
            confirmButton = {
                TextButton(onClick = onUninstallConfirm) {
                    Text(text = stringResource(R.string.remove))
                }
            },
            dismissButton = {
                TextButton(onClick = onUninstallDismiss) {
                    Text(text = stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun ExtensionDetailsHeader(
    state: ExtensionDetailsHeaderUiState,
    onUninstallClick: () -> Unit,
    onAppInfoClick: () -> Unit,
    onWebViewClick: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (state.isObsolete) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.error)
                        .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.obsolete_extension_message),
                    color = MaterialTheme.colorScheme.onError,
                    textAlign = TextAlign.Center,
                )
            }
        }

        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                if (state.icon != null) {
                    AndroidView(
                        factory = { context ->
                            ImageView(context).apply {
                                setImageDrawable(state.icon)
                                scaleType = ImageView.ScaleType.FIT_CENTER
                            }
                        },
                        update = { it.setImageDrawable(state.icon) },
                        modifier = Modifier.size(56.dp),
                    )
                } else {
                    Box(
                        modifier =
                            Modifier
                                .size(56.dp)
                                .background(MaterialTheme.colorScheme.surfaceContainer),
                    )
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.name,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.version_, state.versionName),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.language_, state.langDisplayName),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (state.isNsfw) {
                        Text(
                            text = stringResource(R.string.may_contain_nsfw),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Text(
                        text = state.pkgName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.isShared) {
                    OutlinedButton(
                        onClick = onUninstallClick,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(text = stringResource(R.string.uninstall))
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Button(
                        onClick = onAppInfoClick,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(text = stringResource(R.string.app_info))
                    }
                } else {
                    OutlinedButton(
                        onClick = onUninstallClick,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(text = stringResource(R.string.remove))
                    }
                }
                if (state.showWebViewButton) {
                    Spacer(modifier = Modifier.width(4.dp))
                    OutlinedButton(
                        onClick = onWebViewClick,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(text = stringResource(R.string.open_in_webview))
                    }
                }
            }
        }
    }
}
