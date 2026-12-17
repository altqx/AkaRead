package eu.kanade.tachiyomi.ui.source.globalsearch.compose

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.presentation.browse.GlobalSearchMangaUi
import eu.kanade.tachiyomi.presentation.browse.GlobalSearchScreen
import eu.kanade.tachiyomi.presentation.browse.GlobalSearchSourceUi
import eu.kanade.tachiyomi.presentation.browse.GlobalSearchState

@Composable
fun GlobalSearchComposeScreen(
    state: GlobalSearchState,
    topPadding: Dp = 0.dp,
    bottomPadding: Dp = 0.dp,
    onMangaClick: (GlobalSearchMangaUi) -> Unit = {},
    onMangaLongClick: (GlobalSearchMangaUi) -> Unit = {},
    onSourceClick: (GlobalSearchSourceUi) -> Unit = {},
    onShowOnlyResultsChange: ((Boolean) -> Unit)? = null,
    onPinnedOnlyChange: ((Boolean) -> Unit)? = null,
) {
    GlobalSearchScreen(
        state = state,
        modifier = Modifier.fillMaxSize().padding(top = topPadding, bottom = bottomPadding),
        onMangaClick = onMangaClick,
        onMangaLongClick = onMangaLongClick,
        onSourceClick = onSourceClick,
        onShowOnlyResultsChange = onShowOnlyResultsChange,
        onPinnedOnlyChange = onPinnedOnlyChange,
    )
}
