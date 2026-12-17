package eu.kanade.tachiyomi.ui.webview.compose

import android.view.View
import android.webkit.WebView
import androidx.compose.ui.platform.ComposeView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.viewbinding.ViewBinding

class WebViewComposeBinding(
    val composeView: ComposeView,
    val webView: WebView,
    val swipeRefreshLayout: SwipeRefreshLayout,
) : ViewBinding {
    override fun getRoot(): View = composeView
}
