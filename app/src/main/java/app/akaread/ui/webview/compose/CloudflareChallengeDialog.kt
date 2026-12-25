package app.akaread.ui.webview.compose

import android.graphics.Rect
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.akaread.R
import app.akaread.di.appGraph
import app.akaread.ui.webview.WebViewActivity

@Composable
fun CloudflareChallengeDialog() {
    val context = LocalContext.current
    val queue = context.appGraph.cloudflareChallengeQueue
    val challenges by queue.challenges.collectAsStateWithLifecycle(minActiveState = Lifecycle.State.RESUMED)
    val challenge = challenges.firstOrNull() ?: return
    val webView = challenge.webView ?: return
    val waitingHosts = challenges.drop(1).map { it.host }
    val widgetRect by challenge.widgetRect.collectAsState()
    val windowSize = LocalWindowInfo.current.containerSize

    AlertDialog(
        onDismissRequest = challenge.onCancel,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text(
                text = stringResource(R.string.net_cf_dialog_title),
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.net_cf_dialog_message, challenge.host),
                    style = MaterialTheme.typography.bodyMedium,
                )
                key(challenge.id) {
                    CroppedChallengeWebView(
                        webView = webView,
                        pageSize = windowSize,
                        crop = widgetRect,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
                if (waitingHosts.isNotEmpty()) {
                    Text(
                        text =
                            pluralStringResource(
                                R.plurals.net_cf_waiting_count,
                                waitingHosts.size,
                                waitingHosts.size,
                                waitingHosts.joinToString(),
                            ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(
                    onClick = {
                        val url = challenge.url
                        val host = challenge.host
                        challenge.onCancel()
                        context.startActivity(WebViewActivity.newIntent(context, url, title = host))
                    },
                ) {
                    Text(text = stringResource(R.string.net_cf_open_webview))
                }
                TextButton(onClick = challenge.onCancel) {
                    Text(text = stringResource(android.R.string.cancel))
                }
            }
        },
        properties = DialogProperties(dismissOnClickOutside = false),
    )
}

@Composable
private fun CroppedChallengeWebView(
    webView: WebView,
    pageSize: IntSize,
    crop: Rect?,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        factory = {
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView
        },
        modifier =
            modifier
                .clipToBounds()
                .layout { measurable, constraints ->
                    val measureW = pageSize.width.coerceAtLeast(constraints.maxWidth.coerceAtLeast(1))
                    val measureH = pageSize.height.coerceAtLeast(260.dp.roundToPx())
                    val placeable = measurable.measure(Constraints.fixed(measureW, measureH))
                    val width = (crop?.width() ?: constraints.maxWidth).coerceIn(1, constraints.maxWidth)
                    val height = (crop?.height() ?: 260.dp.roundToPx()).coerceIn(1, constraints.maxHeight)
                    layout(width, height) {
                        placeable.place(-(crop?.left ?: 0), -(crop?.top ?: 0))
                    }
                },
    )
}
