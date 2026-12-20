package eu.kanade.tachiyomi.ui.source.globalsearch.compose

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.presentation.browse.GlobalSearchMangaUi
import eu.kanade.tachiyomi.presentation.browse.GlobalSearchScreen
import eu.kanade.tachiyomi.presentation.browse.GlobalSearchSourceUi
import eu.kanade.tachiyomi.presentation.browse.GlobalSearchState

@Composable
fun GlobalSearchComposeScreen(
    state: GlobalSearchState,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    nestedScrollConnection: NestedScrollConnection? = null,
    onMangaClick: (GlobalSearchMangaUi) -> Unit = {},
    onMangaLongClick: (GlobalSearchMangaUi) -> Unit = {},
    onSourceClick: (GlobalSearchSourceUi) -> Unit = {},
    onShowOnlyResultsChange: ((Boolean) -> Unit)? = null,
    onPinnedOnlyChange: ((Boolean) -> Unit)? = null,
) {
    GlobalSearchScreen(
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        nestedScrollConnection = nestedScrollConnection,
        onMangaClick = onMangaClick,
        onMangaLongClick = onMangaLongClick,
        onSourceClick = onSourceClick,
        onShowOnlyResultsChange = onShowOnlyResultsChange,
        onPinnedOnlyChange = onPinnedOnlyChange,
    )
}
