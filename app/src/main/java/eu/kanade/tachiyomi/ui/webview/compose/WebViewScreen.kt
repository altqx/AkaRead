package eu.kanade.tachiyomi.ui.webview.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import eu.kanade.tachiyomi.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebViewScreen(
    title: String?,
    subtitle: String?,
    progressVisible: Boolean,
    progressIndeterminate: Boolean,
    progress: Float,
    swipeRefreshLayout: SwipeRefreshLayout,
    swipeRefreshEnabled: Boolean,
    swipeRefreshing: Boolean,
    canGoBack: Boolean,
    canGoForward: Boolean,
    showReturnToSource: Boolean,
    showOpenInApp: Boolean,
    contentStartPadding: Dp,
    contentEndPadding: Dp,
    contentBottomPadding: Dp,
    onNavigationClick: () -> Unit,
    onBackClick: () -> Unit,
    onForwardClick: () -> Unit,
    onReturnToSourceClick: () -> Unit,
    onOpenInAppClick: () -> Unit,
    onShareClick: () -> Unit,
    onOpenInBrowserClick: () -> Unit,
    onClearCookiesClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface),
    ) {
        TopAppBar(
            title = {
                Column {
                    Text(
                        text = title.orEmpty(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitle.isNullOrEmpty()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
            navigationIcon = {
                IconButton(onClick = onNavigationClick) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close_24dp),
                        contentDescription = stringResource(R.string.close),
                    )
                }
            },
            actions = {
                if (canGoBack || canGoForward) {
                    IconButton(
                        onClick = onBackClick,
                        enabled = canGoBack,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back_24dp),
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                    IconButton(
                        onClick = onForwardClick,
                        enabled = canGoForward,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_forward_24dp),
                            contentDescription = stringResource(R.string.forward),
                        )
                    }
                }
                if (showReturnToSource) {
                    IconButton(onClick = onReturnToSourceClick) {
                        Icon(
                            painter = painterResource(R.drawable.ic_history_24dp),
                            contentDescription = stringResource(R.string.return_to_source),
                        )
                    }
                }
                if (showOpenInApp) {
                    IconButton(onClick = onOpenInAppClick) {
                        Icon(
                            painter = painterResource(R.drawable.ic_browse_24dp),
                            contentDescription = stringResource(R.string.open_in_app),
                        )
                    }
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_more_vert_24dp),
                            contentDescription = stringResource(R.string.more),
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(text = stringResource(R.string.share)) },
                            onClick = {
                                menuExpanded = false
                                onShareClick()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(text = stringResource(R.string.open_in_browser)) },
                            onClick = {
                                menuExpanded = false
                                onOpenInBrowserClick()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(text = stringResource(R.string.clear_cookies)) },
                            onClick = {
                                menuExpanded = false
                                onClearCookiesClick()
                            },
                        )
                    }
                }
            },
            windowInsets =
                WindowInsets.systemBars
                    .union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
            colors =
                TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surface,
                ),
        )
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(
                        start = contentStartPadding,
                        end = contentEndPadding,
                        bottom = contentBottomPadding,
                    ),
        ) {
            AndroidView(
                factory = { swipeRefreshLayout },
                modifier = Modifier.fillMaxSize(),
                update = { swipeRefresh ->
                    swipeRefresh.isEnabled = swipeRefreshEnabled
                    swipeRefresh.isRefreshing = swipeRefreshing
                },
            )
            if (progressVisible) {
                if (progressIndeterminate) {
                    LinearProgressIndicator(
                        modifier =
                            Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .height(2.dp),
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier =
                            Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .height(2.dp),
                    )
                }
            }
        }
    }
}
