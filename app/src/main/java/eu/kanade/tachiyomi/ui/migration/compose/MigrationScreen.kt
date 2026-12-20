package eu.kanade.tachiyomi.ui.migration.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.presentation.core.components.MangaCover
import eu.kanade.tachiyomi.source.icon
import eu.kanade.tachiyomi.ui.migration.MangaItem
import eu.kanade.tachiyomi.ui.migration.SourceItem
import eu.kanade.tachiyomi.util.system.LocaleHelper
import java.util.Locale

@Composable
fun MigrationScreen(
    state: MigrationUiState,
    contentPadding: PaddingValues,
    onSourceClick: (SourceItem) -> Unit,
    onSourceAllClick: (SourceItem) -> Unit,
    onMangaClick: (MangaItem) -> Unit,
    listState: LazyListState = rememberLazyListState(),
    onScrollProgress: (Float) -> Unit = {},
) {
    val collapseRangePx = with(LocalDensity.current) { 80.dp.toPx() }.coerceAtLeast(1f)
    LaunchedEffect(listState) {
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
            val progress = if (index > 0) 1f else (offset / collapseRangePx).coerceIn(0f, 1f)
            onScrollProgress(progress)
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        LazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize(),
        ) {
            if (state.isSourceList) {
                item(key = "header") {
                    Text(
                        text = stringResource(R.string.select_a_source_then_item_to_migrate),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                items(state.sources, key = { "source_${it.source.id}" }) { item ->
                    SourceRow(
                        item = item,
                        onClick = { onSourceClick(item) },
                        onAllClick = { onSourceAllClick(item) },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
            } else {
                items(state.mangas, key = { "manga_${it.manga.id}" }) { item ->
                    MangaRow(item = item, onClick = { onMangaClick(item) })
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
            }
        }
    }
}

@Composable
private fun SourceRow(
    item: SourceItem,
    onClick: () -> Unit,
    onAllClick: () -> Unit,
) {
    val source = item.source
    val context = LocalContext.current
    val iconModel = remember(source.id) { source.icon() }
    val errorColor = MaterialTheme.colorScheme.error
    val notInstalledText = stringResource(R.string.source_not_installed)
    val orphanedText = stringResource(R.string.orphaned).uppercase()
    val displayLang = LocaleHelper.getSourceDisplayName(source.lang, context)
    val langText =
        buildAnnotatedString {
            when {
                item.isUninstalled ->
                    withStyle(SpanStyle(color = errorColor)) { append(notInstalledText) }
                item.isObsolete -> {
                    append(displayLang)
                    append("  ")
                    withStyle(SpanStyle(color = errorColor)) { append(orphanedText) }
                }
                else -> append(displayLang)
            }
        }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MangaCover(
            model = iconModel,
            modifier =
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(8.dp)),
            contentDescription = null,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text =
                    source.name.replaceFirstChar { it.titlecase(Locale.getDefault()) } +
                        " (${item.numberOfItems})",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = langText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TextButton(onClick = onAllClick) {
            Text(stringResource(R.string.all))
        }
    }
}

@Composable
private fun MangaRow(
    item: MangaItem,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MangaCover(
            model = item.manga,
            modifier =
                Modifier
                    .size(width = 48.dp, height = 68.dp)
                    .clip(RoundedCornerShape(6.dp)),
            contentDescription = item.manga.title,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = item.manga.title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}
