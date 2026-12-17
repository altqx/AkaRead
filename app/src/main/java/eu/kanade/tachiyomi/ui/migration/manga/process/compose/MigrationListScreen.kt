package eu.kanade.tachiyomi.ui.migration.manga.process.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.presentation.core.components.MangaCover
import eu.kanade.tachiyomi.ui.migration.manga.process.MigratingManga
import eu.kanade.tachiyomi.ui.migration.manga.process.MigrationStatus

@Composable
fun MigrationListScreen(
    state: MigrationProcessUiState,
    topPadding: Dp,
    bottomPadding: Dp,
    loadRow: suspend (MigratingManga) -> MigrationProcessRowUi,
    onRowFinished: (Long) -> Unit,
    onFromMangaClick: (Manga) -> Unit,
    onToMangaClick: (Manga) -> Unit,
    onAction: (Int, MigrationProcessAction) -> Unit,
    onCopyClick: () -> Unit,
    onMigrateClick: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(top = topPadding),
        ) {
            item(key = "progress") {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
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
                                if (state.totalCount == 0) {
                                    0f
                                } else {
                                    state.doneCount.toFloat() / state.totalCount.toFloat()
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            itemsIndexed(
                state.items,
                key = { _, item -> item.mangaId },
            ) { index, migrating ->
                MigrationProcessRow(
                    migrating = migrating,
                    reloadToken = state.reloadToken,
                    loadRow = loadRow,
                    onRowFinished = onRowFinished,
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
                enabled = state.allDone,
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
                enabled = state.allDone,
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

@Composable
private fun MigrationProcessRow(
    migrating: MigratingManga,
    reloadToken: Int,
    loadRow: suspend (MigratingManga) -> MigrationProcessRowUi,
    onRowFinished: (Long) -> Unit,
    onFromMangaClick: (Manga) -> Unit,
    onToMangaClick: (Manga) -> Unit,
    onAction: (MigrationProcessAction) -> Unit,
) {
    var rowUi by remember(migrating.mangaId) { mutableStateOf<MigrationProcessRowUi?>(null) }
    var menuExpanded by remember(migrating.mangaId) { mutableStateOf(false) }
    val status = migrating.migrationStatus
    LaunchedEffect(migrating.mangaId, status, migrating.searchResult.content, reloadToken) {
        val loaded = loadRow(migrating)
        rowUi = loaded
        if (status != MigrationStatus.RUNNUNG) {
            onRowFinished(migrating.mangaId)
        }
    }
    val ui = rowUi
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
                    onClick = { ui.to?.let { onToMangaClick(it.manga) } },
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
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.search_manually)) },
                        onClick = {
                            menuExpanded = false
                            onAction(MigrationProcessAction.SEARCH_MANUALLY)
                        },
                    )
                    if (ui?.hasResult == true) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.migrate_now)) },
                            onClick = {
                                menuExpanded = false
                                onAction(MigrationProcessAction.MIGRATE_NOW)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.copy_now)) },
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
                CircularProgressIndicator(modifier = Modifier.size(32.dp))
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
