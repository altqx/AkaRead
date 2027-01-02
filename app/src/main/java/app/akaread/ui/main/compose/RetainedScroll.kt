package app.akaread.ui.main.compose

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

data class HeaderProgress(
    val appBar: Float = 0f,
    val bottomBar: Float = 0f,
)

interface RetainsHeaderProgress {
    var retainedHeaderProgress: HeaderProgress
}

internal data class ListPosition(
    val index: Int = 0,
    val offset: Int = 0,
) {
    fun toListState() = LazyListState(index, offset)
}

internal fun LazyListState.toListPosition() = ListPosition(firstVisibleItemIndex, firstVisibleItemScrollOffset)

@Composable
internal fun ScrollToTopEffect(
    token: Int,
    scrollToTop: suspend () -> Unit,
) {
    var handledToken by rememberSaveable { mutableIntStateOf(token) }
    LaunchedEffect(token) {
        if (token == handledToken) return@LaunchedEffect
        handledToken = token
        if (token > 0) scrollToTop()
    }
}
