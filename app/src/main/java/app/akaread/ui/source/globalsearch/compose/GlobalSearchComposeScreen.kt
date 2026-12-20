package app.akaread.ui.source.globalsearch.compose

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.unit.dp
import app.akaread.presentation.browse.GlobalSearchMangaUi
import app.akaread.presentation.browse.GlobalSearchScreen
import app.akaread.presentation.browse.GlobalSearchSourceUi
import app.akaread.presentation.browse.GlobalSearchState

@Composable
fun GlobalSearchComposeScreen(
    state: GlobalSearchState,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    nestedScrollConnection: NestedScrollConnection? = null,
    listState: LazyListState = rememberLazyListState(),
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
        listState = listState,
        onMangaClick = onMangaClick,
        onMangaLongClick = onMangaLongClick,
        onSourceClick = onSourceClick,
        onShowOnlyResultsChange = onShowOnlyResultsChange,
        onPinnedOnlyChange = onPinnedOnlyChange,
    )
}
