package app.akaread.ui.webview.compose

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import app.akaread.R
import app.akaread.presentation.core.components.AkaDropdownMenu
import app.akaread.presentation.core.components.AkaDropdownMenuDivider
import app.akaread.presentation.core.components.AkaDropdownMenuItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebViewScreen(
    title: String?,
    subtitle: String?,
    tabCount: Int,
    showCloudflareHelp: Boolean,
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
    onCloseTabClick: () -> Unit,
    onBackClick: () -> Unit,
    onForwardClick: () -> Unit,
    onRefreshClick: () -> Unit,
    onReturnToSourceClick: () -> Unit,
    onOpenInAppClick: () -> Unit,
    onShareClick: () -> Unit,
    onCopyUrlClick: () -> Unit,
    onOpenInBrowserClick: () -> Unit,
    onClearCookiesClick: () -> Unit,
    onInspectCookiesClick: () -> Unit = {},
    adBlockEnabled: Boolean = false,
    adBlockPausedForSite: Boolean = false,
    adBlockedCount: Int = 0,
    onToggleAdBlockSiteClick: () -> Unit = {},
    onCloudflareHelpClick: () -> Unit,
    onDismissCloudflareHelpClick: () -> Unit,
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = title.orEmpty(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (tabCount > 1) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ) {
                                Text(
                                    text = tabCount.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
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
                if (tabCount > 1) {
                    IconButton(onClick = onCloseTabClick) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close_circle_24dp),
                            contentDescription = stringResource(R.string.webview_close_tab),
                        )
                    }
                }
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
                    AkaDropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        AkaDropdownMenuItem(
                            text = stringResource(R.string.webview_refresh),
                            onClick = {
                                menuExpanded = false
                                onRefreshClick()
                            },
                        )
                        AkaDropdownMenuItem(
                            text = stringResource(R.string.share),
                            onClick = {
                                menuExpanded = false
                                onShareClick()
                            },
                        )
                        AkaDropdownMenuItem(
                            text = stringResource(R.string.webview_copy_url),
                            onClick = {
                                menuExpanded = false
                                onCopyUrlClick()
                            },
                        )
                        AkaDropdownMenuItem(
                            text = stringResource(R.string.open_in_browser),
                            onClick = {
                                menuExpanded = false
                                onOpenInBrowserClick()
                            },
                        )
                        if (adBlockEnabled) {
                            AkaDropdownMenuItem(
                                text =
                                    if (adBlockPausedForSite) {
                                        stringResource(R.string.net_adblock_resume_site)
                                    } else if (adBlockedCount > 0) {
                                        stringResource(R.string.net_adblock_blocked_count, adBlockedCount)
                                    } else {
                                        stringResource(R.string.net_adblock_pause_site)
                                    },
                                onClick = {
                                    menuExpanded = false
                                    onToggleAdBlockSiteClick()
                                },
                            )
                        }
                        AkaDropdownMenuItem(
                            text = stringResource(R.string.net_cookies_title),
                            onClick = {
                                menuExpanded = false
                                onInspectCookiesClick()
                            },
                        )
                        AkaDropdownMenuDivider()
                        AkaDropdownMenuItem(
                            text = stringResource(R.string.clear_cookies),
                            destructive = true,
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
        AnimatedVisibility(
            visible = showCloudflareHelp,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Surface(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            start = contentStartPadding + 12.dp,
                            end = contentEndPadding + 12.dp,
                            top = 4.dp,
                            bottom = 6.dp,
                        ),
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onCloudflareHelpClick)
                            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_info_outline_24dp),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.information_cloudflare_help),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = onDismissCloudflareHelpClick,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close_24dp),
                            contentDescription = stringResource(R.string.close),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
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
