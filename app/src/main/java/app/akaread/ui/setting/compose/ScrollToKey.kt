package app.akaread.ui.setting.compose

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import app.akaread.presentation.browse.scrollOffsetFromTopPx
import kotlinx.coroutines.delay
import kotlin.coroutines.cancellation.CancellationException

class ScrollToKeyState {
    var key by mutableStateOf<String?>(null)
    var activeListState: LazyListState? = null

    fun scrollOffsetFromTopPx(): Int = activeListState?.scrollOffsetFromTopPx() ?: 0

    fun request(key: String?) {
        this.key = key
    }

    fun consume(key: String?) {
        if (this.key == key) {
            this.key = null
        }
    }
}

val LocalScrollToKeyState = staticCompositionLocalOf<ScrollToKeyState?> { null }

@Composable
fun rememberScrollToKeyEffect(
    listState: LazyListState,
    keyToIndex: Map<String, Int>,
): String? {
    val scrollState = LocalScrollToKeyState.current
    val key = scrollState?.key
    val currentKeyToIndex by rememberUpdatedState(keyToIndex)
    var highlightedKey by remember { mutableStateOf<String?>(null) }

    DisposableEffect(scrollState, listState) {
        scrollState?.activeListState = listState
        onDispose {
            if (scrollState?.activeListState === listState) {
                scrollState.activeListState = null
            }
        }
    }

    LaunchedEffect(key) {
        if (key == null) {
            highlightedKey = null
            return@LaunchedEffect
        }
        val index = currentKeyToIndex[key]
        if (index != null) {
            try {
                listState.animateScrollToItem(index)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Index may be stale if item conditions changed; consume anyway.
            }
            highlightedKey = key
            delay(1600)
            highlightedKey = null
        }
        scrollState?.consume(key)
    }

    return highlightedKey
}
