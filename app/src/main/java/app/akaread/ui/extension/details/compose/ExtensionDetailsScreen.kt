package app.akaread.ui.extension.details.compose

import android.view.ViewGroup
import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExtensionOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.updatePadding
import app.akaread.R
import app.akaread.extension.model.ContentWarning
import app.akaread.presentation.core.components.EmptyScreen
import app.akaread.presentation.core.components.HostWindowBlurEffect

@Composable
fun ExtensionDetailsScreen(
    headerState: ExtensionDetailsHeaderUiState?,
    extensionMissing: Boolean,
    showUninstallDialog: Boolean,
    prefsView: android.view.View,
    contentPadding: PaddingValues,
    onUninstallConfirm: () -> Unit,
    onUninstallDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val topPx = with(density) { contentPadding.calculateTopPadding().roundToPx() }
    val bottomPx = with(density) { contentPadding.calculateBottomPadding().roundToPx() }
    val startPx = with(density) { contentPadding.calculateLeftPadding(layoutDirection).roundToPx() }
    val endPx = with(density) { contentPadding.calculateRightPadding(layoutDirection).roundToPx() }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        if (extensionMissing) {
            EmptyScreen(
                title = stringResource(R.string.source_not_installed),
                icon = Icons.Filled.ExtensionOff,
                modifier = Modifier.fillMaxSize().padding(contentPadding),
            )
        } else {
            AndroidView(
                factory = {
                    (prefsView.parent as? ViewGroup)?.removeView(prefsView)
                    prefsView.apply {
                        updatePadding(left = startPx, top = topPx, right = endPx, bottom = bottomPx)
                    }
                },
                update = { view ->
                    view.updatePadding(left = startPx, top = topPx, right = endPx, bottom = bottomPx)
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    if (showUninstallDialog && headerState != null) {
        HostWindowBlurEffect()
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExtensionDetailsHeader(
    state: ExtensionDetailsHeaderUiState,
    onUninstallClick: () -> Unit,
    onAppInfoClick: () -> Unit,
    onWebViewClick: () -> Unit,
    modifier: Modifier = Modifier,
    onHeaderClick: () -> Unit = {},
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (state.isObsolete) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.errorContainer)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.obsolete_extension_message),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    textAlign = TextAlign.Center,
                )
            }
        }

        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onHeaderClick),
                verticalAlignment = Alignment.Top,
            ) {
                if (state.icon != null) {
                    AndroidView(
                        factory = { context ->
                            ImageView(context).apply {
                                setImageDrawable(state.icon)
                                scaleType = ImageView.ScaleType.FIT_CENTER
                            }
                        },
                        update = { it.setImageDrawable(state.icon) },
                        modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)),
                    )
                } else {
                    Box(
                        modifier =
                            Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer),
                    )
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.version_, state.versionName),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.language_, state.langDisplayName),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.isNsfw) {
                        val warningRes =
                            when (state.contentWarning) {
                                ContentWarning.MIXED -> R.string.ext_content_warning_mixed_description
                                else -> R.string.may_contain_nsfw
                            }
                        Text(
                            text = stringResource(warningRes),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    Text(
                        text = state.pkgName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = onUninstallClick) {
                    Text(
                        text = stringResource(if (state.isShared) R.string.uninstall else R.string.remove),
                        maxLines = 1,
                    )
                }
                if (state.isShared) {
                    Button(onClick = onAppInfoClick) {
                        Text(text = stringResource(R.string.app_info), maxLines = 1)
                    }
                }
                if (state.showWebViewButton) {
                    FilledTonalButton(onClick = onWebViewClick) {
                        Text(text = stringResource(R.string.open_in_webview), maxLines = 1)
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
