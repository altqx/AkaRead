package eu.kanade.tachiyomi.presentation.browse

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.presentation.core.components.MangaCover

data class GlobalSearchMangaUi(
    val id: Long? = null,
    val title: String,
    val coverModel: Any? = null,
    val subtitle: String? = null,
    val isFavorite: Boolean = false,
    val isDuplicateInLibrary: Boolean = false,
    val unreadCount: Int = 0,
)

data class GlobalSearchSourceUi(
    val sourceId: Long,
    val sourceName: String,
    val langDisplayName: String? = null,
    val highlighted: Boolean = false,
    val filterNote: String? = null,
    val filtersOnlySkipped: Boolean = false,
    val results: List<GlobalSearchMangaUi>? = null,
)

data class GlobalSearchState(
    val query: String = "",
    val sources: List<GlobalSearchSourceUi> = emptyList(),
    val loadingFooterVisible: Boolean = false,
    val showOnlyResults: Boolean = false,
    val pinnedOnly: Boolean = false,
    val showSourceFilter: Boolean = false,
    val emptyText: String? = null,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlobalSearchScreen(
    state: GlobalSearchState,
    modifier: Modifier = Modifier,
    onMangaClick: (GlobalSearchMangaUi) -> Unit = {},
    onMangaLongClick: (GlobalSearchMangaUi) -> Unit = {},
    onSourceClick: (GlobalSearchSourceUi) -> Unit = {},
    onShowOnlyResultsChange: ((Boolean) -> Unit)? = null,
    onPinnedOnlyChange: ((Boolean) -> Unit)? = null,
) {
    LazyColumn(modifier = modifier.fillMaxSize()) {
        if (state.showSourceFilter && (onShowOnlyResultsChange != null || onPinnedOnlyChange != null)) {
            item(key = "filter_header", contentType = "filter_header") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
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
            }
        }

        if (state.sources.isEmpty() && !state.loadingFooterVisible) {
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

        items(state.sources, key = { it.sourceId }, contentType = { "source_card" }) { source ->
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
                    CircularProgressIndicator(modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.loading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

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
                    style = MaterialTheme.typography.bodyLarge,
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
            source.results == null -> {
                Box(
                    modifier = Modifier.fillMaxWidth().height(208.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            source.results.isEmpty() -> {
                Text(
                    text = stringResource(if (source.filtersOnlySkipped) R.string.no_filters_applied else R.string.no_results_found),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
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

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun MangaGridSection(
    mangas: List<GlobalSearchMangaUi>,
    onItemClick: (GlobalSearchMangaUi) -> Unit,
    onItemLongClick: (GlobalSearchMangaUi) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        mangas.forEach { manga ->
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
        modifier = modifier.width(120.dp).combinedClickable(role = Role.Button, onClick = onClick, onLongClick = onLongClick),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(6.dp)),
        ) {
            MangaCover(
                model = manga.coverModel,
                modifier = Modifier.fillMaxSize().then(if (dimmed) Modifier.alpha(0.34f) else Modifier),
                contentDescription = manga.title,
            )
            if (manga.isFavorite) {
                GridBadge(text = stringResource(R.string.in_library), modifier = Modifier.align(Alignment.TopStart))
            } else if (manga.unreadCount > 0) {
                GridBadge(text = manga.unreadCount.toString(), modifier = Modifier.align(Alignment.TopStart))
            }
            if (manga.isDuplicateInLibrary) {
                GridBadge(text = stringResource(R.string.duplicate_in_library), modifier = Modifier.align(Alignment.TopEnd))
            }
        }
        Text(
            text = manga.title,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (!manga.subtitle.isNullOrBlank()) {
            Text(
                text = manga.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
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
        modifier = modifier.padding(4.dp),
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
