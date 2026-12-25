package app.akaread.presentation.browse

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.presentation.core.components.LoadingScreen
import app.akaread.presentation.core.components.MangaCover

@Immutable
data class GlobalSearchMangaUi(
    val id: Long? = null,
    val sourceId: Long = 0L,
    val title: String,
    val coverModel: Any? = null,
    val subtitle: String? = null,
    val isFavorite: Boolean = false,
    val isDuplicateInLibrary: Boolean = false,
    val unreadCount: Int = 0,
)

@Immutable
data class GlobalSearchSourceUi(
    val sourceId: Long,
    val sourceName: String,
    val langDisplayName: String? = null,
    val highlighted: Boolean = false,
    val filterNote: String? = null,
    val filtersOnlySkipped: Boolean = false,
    val results: List<GlobalSearchMangaUi>? = null,
    val isError: Boolean = false,
    val errorMessage: String? = null,
)

@Immutable
data class GlobalSearchState(
    val query: String = "",
    val sources: List<GlobalSearchSourceUi> = emptyList(),
    val isLoading: Boolean = false,
    val loadingFooterVisible: Boolean = false,
    val showOnlyResults: Boolean = false,
    val pinnedOnly: Boolean = false,
    val showSourceFilter: Boolean = false,
    val emptyText: String? = null,
    val progress: Int = 0,
    val total: Int = 0,
) {
    val isSearching: Boolean
        get() = total > 0 && progress < total
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GlobalSearchScreen(
    state: GlobalSearchState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    nestedScrollConnection: NestedScrollConnection? = null,
    listState: LazyListState = rememberLazyListState(),
    onMangaClick: (GlobalSearchMangaUi) -> Unit = {},
    onMangaLongClick: (GlobalSearchMangaUi) -> Unit = {},
    onSourceClick: (GlobalSearchSourceUi) -> Unit = {},
    onShowOnlyResultsChange: ((Boolean) -> Unit)? = null,
    onPinnedOnlyChange: ((Boolean) -> Unit)? = null,
) {
    if (state.isLoading && state.sources.isEmpty()) {
        LoadingScreen(modifier = modifier.fillMaxSize().padding(contentPadding))
        return
    }

    val scrollModifier =
        if (nestedScrollConnection != null) {
            Modifier.nestedScroll(nestedScrollConnection)
        } else {
            Modifier
        }

    val sourceKeys = remember(state.sources) { buildUniqueGlobalSearchSourceKeys(state.sources) }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().then(scrollModifier),
        contentPadding = contentPadding,
    ) {
        val showFilterRow =
            state.showSourceFilter && (onShowOnlyResultsChange != null || onPinnedOnlyChange != null)
        if (showFilterRow || state.isSearching) {
            item(key = "filter_header", contentType = "filter_header") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showFilterRow) {
                            if (onPinnedOnlyChange != null) {
                                FilterChip(
                                    onClick = { onPinnedOnlyChange(!state.pinnedOnly) },
                                    label = { Text(stringResource(R.string.pinned_only)) },
                                    selected = state.pinnedOnly,
                                )
                            }
                            if (onShowOnlyResultsChange != null) {
                                FilterChip(
                                    onClick = { onShowOnlyResultsChange(!state.showOnlyResults) },
                                    label = { Text(stringResource(R.string.has_results)) },
                                    selected = state.showOnlyResults,
                                )
                            }
                        }
                        if (state.isSearching) {
                            Spacer(modifier = Modifier.weight(1f))
                            Text(
                                text = stringResource(R.string.global_search_progress, state.progress, state.total),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                    if (state.isSearching) {
                        if (state.progress > 0) {
                            LinearProgressIndicator(
                                progress = { state.progress / state.total.toFloat() },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }

        if (state.sources.isEmpty() && !state.loadingFooterVisible && !state.isLoading) {
            item(key = "empty", contentType = "empty") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = state.emptyText ?: stringResource(R.string.no_results_found),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        itemsIndexed(
            items = state.sources,
            key = { index, source -> sourceKeys.getOrElse(index) { source.sourceId } },
            contentType = { _, _ -> "source_card" },
        ) { _, source ->
            GlobalSearchSourceCard(
                source = source,
                onMangaClick = onMangaClick,
                onMangaLongClick = onMangaLongClick,
                onSourceClick = { onSourceClick(source) },
            )
        }

        if (state.loadingFooterVisible) {
            item(key = "loading_footer", contentType = "footer") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LoadingIndicator(modifier = Modifier.size(28.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text =
                            if (state.total > 0) {
                                stringResource(R.string.loading) +
                                    " (" +
                                    stringResource(R.string.global_search_progress, state.progress, state.total) +
                                    ")"
                            } else {
                                stringResource(R.string.loading)
                            },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GlobalSearchSourceCard(
    source: GlobalSearchSourceUi,
    onMangaClick: (GlobalSearchMangaUi) -> Unit,
    onMangaLongClick: (GlobalSearchMangaUi) -> Unit,
    onSourceClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        role = Role.Button,
                        onClick = onSourceClick,
                    ).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = (if (source.highlighted) "▶ " else "") + source.sourceName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = listOfNotNull(source.langDisplayName, source.filterNote).joinToString(" • ")
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                painter = painterResource(R.drawable.ic_arrow_forward_24dp),
                contentDescription = stringResource(R.string.more),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        when {
            source.isError -> {
                GlobalSearchErrorResultItem(message = source.errorMessage)
            }
            source.results == null -> {
                Box(
                    modifier = Modifier.fillMaxWidth().height(180.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    LoadingIndicator()
                }
            }
            source.results.isEmpty() -> {
                Text(
                    text = stringResource(if (source.filtersOnlySkipped) R.string.no_filters_applied else R.string.no_results_found),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                )
            }
            else -> {
                MangaGridSection(
                    mangas = source.results,
                    onItemClick = onMangaClick,
                    onItemLongClick = onMangaLongClick,
                )
            }
        }
    }
}

@Composable
internal fun GlobalSearchErrorResultItem(
    message: String?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = message?.takeIf { it.isNotBlank() } ?: stringResource(R.string.unknown_error),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun MangaGridSection(
    mangas: List<GlobalSearchMangaUi>,
    onItemClick: (GlobalSearchMangaUi) -> Unit,
    onItemLongClick: (GlobalSearchMangaUi) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val itemKeys = remember(mangas) { buildUniqueGlobalSearchMangaKeys(mangas) }
    LazyRow(
        modifier = modifier.fillMaxWidth().padding(bottom = 12.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        itemsIndexed(
            items = mangas,
            key = { index, _ -> itemKeys.getOrElse(index) { "idx-$index" } },
            contentType = { _, _ -> "global-search-manga" },
        ) { _, manga ->
            GlobalSearchMangaGridItem(
                manga = manga,
                onClick = { onItemClick(manga) },
                onLongClick = { onItemLongClick(manga) },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GlobalSearchMangaGridItem(
    manga: GlobalSearchMangaUi,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dimmed = manga.isFavorite || manga.isDuplicateInLibrary
    Column(
        modifier = modifier.width(112.dp).combinedClickable(role = Role.Button, onClick = onClick, onLongClick = onLongClick),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)),
        ) {
            MangaCover(
                model = manga.coverModel,
                modifier = Modifier.fillMaxSize().then(if (dimmed) Modifier.alpha(0.38f) else Modifier),
                contentDescription = manga.title,
            )
            Column(
                modifier = Modifier.align(Alignment.TopStart).padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (manga.isFavorite) {
                    GridBadge(text = stringResource(R.string.in_library))
                } else if (manga.unreadCount > 0) {
                    GridBadge(text = manga.unreadCount.toString())
                }
                if (manga.isDuplicateInLibrary) {
                    GridBadge(text = stringResource(R.string.duplicate_in_library))
                }
            }
        }
        Text(
            text = manga.title,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (!manga.subtitle.isNullOrBlank()) {
            Text(
                text = manga.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun GridBadge(
    text: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(4.dp),
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
            maxLines = 1,
        )
    }
}

internal fun buildUniqueGlobalSearchSourceKeys(sources: List<GlobalSearchSourceUi>): List<Any> {
    if (sources.isEmpty()) return emptyList()
    val counts = HashMap<Long, Int>(sources.size)
    return sources.map { source ->
        val count = (counts[source.sourceId] ?: 0) + 1
        counts[source.sourceId] = count
        if (count == 1) source.sourceId else "${source.sourceId}#$count"
    }
}

internal fun buildUniqueGlobalSearchMangaKeys(mangas: List<GlobalSearchMangaUi>): List<Any> {
    if (mangas.isEmpty()) return emptyList()
    val counts = HashMap<Any, Int>(mangas.size)
    return mangas.map { manga ->
        val id = manga.id
        val baseKey: Any =
            if (id != null && id != -1L) {
                "${manga.sourceId}-$id"
            } else {
                "${manga.sourceId}-${manga.title}"
            }
        val count = (counts[baseKey] ?: 0) + 1
        counts[baseKey] = count
        if (count == 1) baseKey else "$baseKey#$count"
    }
}
