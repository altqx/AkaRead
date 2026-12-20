package app.akaread.ui.migration.manga.process.compose

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import app.akaread.R
import app.akaread.data.database.models.Manga
import app.akaread.presentation.core.components.AkaDropdownMenu
import app.akaread.presentation.core.components.AkaDropdownMenuItem
import app.akaread.presentation.core.components.HostWindowBlurEffect
import app.akaread.presentation.core.components.MangaCover
import app.akaread.ui.main.compose.rememberBlurBarsEnabled
import app.akaread.ui.migration.manga.process.MigratingManga
import app.akaread.ui.migration.manga.process.MigrationStatus

@Composable
fun MigrationListScreen(
    state: MigrationProcessUiState,
    contentPadding: PaddingValues,
    onFromMangaClick: (Manga) -> Unit,
    onToMangaClick: (Manga) -> Unit,
    onAction: (Int, MigrationProcessAction) -> Unit,
    onCopyClick: () -> Unit,
    onMigrateClick: () -> Unit,
    onCancelBatchMigration: () -> Unit = {},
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

    val topPadding = contentPadding.calculateTopPadding()
    val bottomPadding = contentPadding.calculateBottomPadding()
    val itemKeys =
        remember(state.items) {
            val counts = HashMap<Long, Int>(state.items.size)
            state.items.map { item ->
                val count = (counts[item.mangaId] ?: 0) + 1
                counts[item.mangaId] = count
                if (count == 1) item.mangaId else "${item.mangaId}#$count"
            }
        }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = topPadding, bottom = 8.dp),
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
            ) {
                item(key = "progress") {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(
                            text =
                                stringResource(R.string.migration) +
                                    " (${state.doneCount}/${state.totalCount})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (state.totalCount > 0) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = {
                                    state.doneCount.toFloat() / state.totalCount.toFloat()
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                itemsIndexed(
                    state.items,
                    key = { index, item -> itemKeys.getOrElse(index) { "${item.mangaId}_$index" } },
                ) { index, migrating ->
                    MigrationProcessRow(
                        migrating = migrating,
                        ui = state.rows[migrating.mangaId],
                        onFromMangaClick = onFromMangaClick,
                        onToMangaClick = onToMangaClick,
                        onAction = { action -> onAction(index, action) },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
            }
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 16.dp,
                            end = 16.dp,
                            top = 8.dp,
                            bottom = bottomPadding + 16.dp,
                        ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onCopyClick,
                    enabled = state.allDone && state.batchMigration == null,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_content_copy_24dp),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.copy_value))
                }
                Button(
                    onClick = onMigrateClick,
                    enabled = state.allDone && state.batchMigration == null,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_done_all_24dp),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.migrate))
                }
            }
        }
    }

    val batch = state.batchMigration
    if (batch != null) {
        HostWindowBlurEffect()
        val blurEnabled = rememberBlurBarsEnabled()
        AlertDialog(
            onDismissRequest = {},
            shape = RoundedCornerShape(28.dp),
            containerColor =
                if (blurEnabled) {
                    MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
            properties =
                DialogProperties(
                    dismissOnBackPress = false,
                    dismissOnClickOutside = false,
                ),
            title = {
                Text(
                    text =
                        stringResource(
                            if (batch.isCopy) R.string.copying_manga else R.string.migrating_manga,
                        ),
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (batch.currentTitle.isNotBlank()) {
                        Text(
                            text = batch.currentTitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    LinearProgressIndicator(
                        progress = {
                            if (batch.total > 0) {
                                (batch.completed.toFloat() / batch.total.toFloat()).coerceIn(0f, 1f)
                            } else {
                                0f
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = stringResource(R.string.migration_progress_count, batch.completed, batch.total),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = onCancelBatchMigration) {
                    Text(text = stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun MigrationProcessRow(
    migrating: MigratingManga,
    ui: MigrationProcessRowUi?,
    onFromMangaClick: (Manga) -> Unit,
    onToMangaClick: (Manga) -> Unit,
    onAction: (MigrationProcessAction) -> Unit,
) {
    var menuExpanded by remember(migrating.mangaId) { mutableStateOf(false) }
    val status = migrating.migrationStatus
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProcessCard(
            card = ui?.from,
            isLoading = ui?.from == null,
            modifier = Modifier.weight(1f),
            onClick = { ui?.from?.let { onFromMangaClick(it.manga) } },
        )
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right_24dp),
            contentDescription = stringResource(R.string.migrating_to),
            modifier = Modifier.size(25.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when {
            status == MigrationStatus.RUNNUNG -> {
                ProcessCard(
                    card = null,
                    isLoading = true,
                    showProgress = true,
                    modifier = Modifier.weight(1f),
                    onClick = {},
                )
            }
            ui?.to != null -> {
                ProcessCard(
                    card = ui.to,
                    isLoading = false,
                    modifier = Modifier.weight(1f),
                    onClick = { onToMangaClick(ui.to.manga) },
                )
            }
            else -> {
                Box(
                    modifier = Modifier.weight(1f).aspectRatio(2f / 3f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.no_alternatives_found),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
            }
        }
        if (status == MigrationStatus.RUNNUNG) {
            IconButton(onClick = { onAction(MigrationProcessAction.SKIP) }) {
                Icon(
                    painter = painterResource(R.drawable.ic_close_24dp),
                    contentDescription = stringResource(R.string.dont_migrate),
                )
            }
        } else {
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_more_vert_24dp),
                        contentDescription = null,
                    )
                }
                AkaDropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    AkaDropdownMenuItem(
                        text = stringResource(R.string.search_manually),
                        onClick = {
                            menuExpanded = false
                            onAction(MigrationProcessAction.SEARCH_MANUALLY)
                        },
                    )
                    AkaDropdownMenuItem(
                        text = stringResource(R.string.dont_migrate),
                        onClick = {
                            menuExpanded = false
                            onAction(MigrationProcessAction.SKIP)
                        },
                    )
                    if (ui?.hasResult == true) {
                        AkaDropdownMenuItem(
                            text = stringResource(R.string.migrate_now),
                            onClick = {
                                menuExpanded = false
                                onAction(MigrationProcessAction.MIGRATE_NOW)
                            },
                        )
                        AkaDropdownMenuItem(
                            text = stringResource(R.string.copy_now),
                            onClick = {
                                menuExpanded = false
                                onAction(MigrationProcessAction.COPY_NOW)
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ProcessCard(
    card: MigrationProcessCardUi?,
    isLoading: Boolean,
    modifier: Modifier = Modifier,
    showProgress: Boolean = false,
    onClick: () -> Unit,
) {
    Column(
        modifier =
            modifier
                .clickable(enabled = card != null, onClick = onClick)
                .padding(4.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (card != null) {
                MangaCover(
                    model = card.manga,
                    modifier = Modifier.fillMaxSize(),
                    contentDescription = card.manga.title,
                )
            } else if (showProgress || isLoading) {
                LoadingIndicator(modifier = Modifier.size(36.dp))
            }
        }
        if (card != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = card.manga.title.ifBlank { stringResource(R.string.unknown) },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = card.sourceName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = card.latestText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
