package app.akaread.network.interceptor

import android.graphics.Rect
import android.webkit.WebView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

class InteractiveCloudflareChallenge(
    val id: Long,
    val host: String,
    val url: String,
    val webView: WebView?,
    val onCancel: () -> Unit,
    val onOpenInWebView: (() -> Unit)? = null,
) {
    val widgetRect: MutableStateFlow<Rect?> = MutableStateFlow(null)
}

class CloudflareChallengeQueue(
    private val enabledProvider: () -> Boolean = { true },
) {
    private val nextId = AtomicLong(1L)
    private val _challenges = MutableStateFlow<List<InteractiveCloudflareChallenge>>(emptyList())
    val challenges: StateFlow<List<InteractiveCloudflareChallenge>> = _challenges.asStateFlow()

    fun nextChallengeId(): Long = nextId.getAndIncrement()

    fun enqueue(challenge: InteractiveCloudflareChallenge): Boolean {
        if (!enabledProvider() || _challenges.subscriptionCount.value == 0) {
            return false
        }
        _challenges.update { it + challenge }
        return true
    }

    fun remove(challenge: InteractiveCloudflareChallenge) {
        _challenges.update { current -> current.filterNot { it.id == challenge.id } }
    }
}
