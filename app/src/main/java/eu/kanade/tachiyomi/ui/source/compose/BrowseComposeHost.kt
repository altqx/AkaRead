package eu.kanade.tachiyomi.ui.source.compose

import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import eu.kanade.tachiyomi.presentation.browse.BrowseSourceUi
import eu.kanade.tachiyomi.presentation.browse.SourceLanguageSectionUi
import eu.kanade.tachiyomi.presentation.browse.SourceListScreen
import eu.kanade.tachiyomi.presentation.browse.SourceListState

@Composable
fun BrowseComposeHost(
    state: SourceListState,
    topPadding: Dp,
    bottomPadding: Dp,
    sheetCoordinator: ViewGroup,
    onSourceClick: (BrowseSourceUi) -> Unit,
    onPinClick: (BrowseSourceUi) -> Unit,
    onLatestClick: (BrowseSourceUi) -> Unit,
    onLanguageClick: (SourceLanguageSectionUi) -> Unit,
    onLongPress: (BrowseSourceUi) -> Unit = {},
    onSwipeHide: ((BrowseSourceUi) -> Unit)? = null,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        SourceListScreen(
            state = state,
            modifier = Modifier.fillMaxSize().padding(top = topPadding, bottom = bottomPadding),
            onSourceClick = onSourceClick,
            onPinClick = onPinClick,
            onLatestClick = onLatestClick,
            onLanguageClick = onLanguageClick,
            onLongPress = onLongPress,
            onSwipeHide = onSwipeHide,
        )
        AndroidView(
            factory = { sheetCoordinator },
            modifier = Modifier.fillMaxSize(),
        )
    }
}
