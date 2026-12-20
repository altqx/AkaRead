package eu.kanade.tachiyomi.ui.migration.manga.design.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.presentation.core.components.MangaCover
import eu.kanade.tachiyomi.source.icon

@Composable
fun PreMigrationScreen(
    state: PreMigrationUiState,
    contentPadding: PaddingValues,
    onToggle: (Int) -> Unit,
    onMoveUp: (Int) -> Unit,
    onMoveDown: (Int) -> Unit,
    onMigrateClick: () -> Unit,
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

    val bottomInset = contentPadding.calculateBottomPadding()
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                contentPadding =
                    PaddingValues(
                        top = contentPadding.calculateTopPadding(),
                        bottom = bottomInset + 88.dp,
                    ),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(state.sources, key = { _, item -> item.source.id }) { index, item ->
                    PreMigrationRow(
                        item = item,
                        canMoveUp = index > 0,
                        canMoveDown = index < state.sources.lastIndex,
                        onClick = { onToggle(index) },
                        onMoveUp = { onMoveUp(index) },
                        onMoveDown = { onMoveDown(index) },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
            }
            ExtendedFloatingActionButton(
                onClick = onMigrateClick,
                modifier =
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = bottomInset + 16.dp),
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_swap_calls_24dp),
                        contentDescription = null,
                    )
                },
                text = { Text(stringResource(R.string.migrate)) },
            )
        }
    }
}

@Composable
private fun PreMigrationRow(
    item: PreMigrationSourceUi,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onClick: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
) {
    val source = item.source
    val iconModel = remember(source.id) { source.icon() }
    val alpha = if (item.enabled) 1f else 0.3f
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MangaCover(
            model = iconModel,
            modifier =
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .alpha(alpha),
            contentDescription = null,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.displayName,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDecoration = if (item.enabled) TextDecoration.None else TextDecoration.LineThrough,
                modifier = Modifier.alpha(alpha),
            )
        }
        Column {
            IconButton(onClick = onMoveUp, enabled = canMoveUp, modifier = Modifier.size(36.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_upward_24dp),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(onClick = onMoveDown, enabled = canMoveDown, modifier = Modifier.size(36.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_downward_24dp),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Checkbox(checked = item.enabled, onCheckedChange = { onClick() })
    }
}
