package app.akaread.ui.more.stats.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.akaread.R

private data class StatCellData(
    val value: String,
    val label: String,
    val showStar: Boolean = false,
    val tooltipText: String? = null,
)

@Composable
fun StatsOverviewScreen(
    state: StatsOverviewUiState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    listState: LazyListState = rememberLazyListState(),
    onViewDetailsClick: () -> Unit = {},
) {
    val sectionTitleStyle = MaterialTheme.typography.labelLarge
    val cells =
        listOf(
            StatCellData(state.totalManga.toString(), stringResource(R.string.titles_in_library)),
            StatCellData(state.totalChapters.toString(), stringResource(R.string.total_chapters)),
            StatCellData(state.chaptersRead.toString(), stringResource(R.string.chapters_read)),
            StatCellData(
                state.meanScoreText,
                stringResource(R.string.mean_tracking_score),
                showStar = state.showMeanScoreStar,
            ),
            StatCellData(state.trackedManga.toString(), stringResource(R.string.tracked_titles)),
            StatCellData(state.globalUpdateManga.toString(), stringResource(R.string.titles_in_global_update)),
            StatCellData(state.chaptersDownloaded.toString(), stringResource(R.string.downloaded_chapters)),
            StatCellData(
                state.readDurationText,
                stringResource(R.string.read_duration),
                tooltipText = state.readDurationTooltip,
            ),
            StatCellData(state.localManga.toString(), stringResource(R.string.local_titles)),
            StatCellData(state.totalTags.toString(), stringResource(R.string.tags)),
            StatCellData(state.sourcesCount.toString(), stringResource(R.string.sources)),
            StatCellData(state.trackersCount.toString(), stringResource(R.string.trackers)),
        )

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
        ) {
            if (state.showDetailsButton) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        OutlinedButton(onClick = onViewDetailsClick) {
                            Icon(
                                painter = painterResource(R.drawable.ic_brief),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.view_detailed_statistics))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }

            item {
                Text(
                    text = stringResource(R.string.general),
                    style = sectionTitleStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = if (state.showDetailsButton) 0.dp else 8.dp, bottom = 20.dp),
                )
            }

            item {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val columns = if (maxWidth < 400.dp) 2 else 4
                    val rows = cells.chunked(columns)
                    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                        rows.forEach { rowCells ->
                            Row(modifier = Modifier.fillMaxWidth()) {
                                rowCells.forEach { cell ->
                                    StatsValueCell(
                                        value = cell.value,
                                        label = cell.label,
                                        showStar = cell.showStar,
                                        tooltipText = cell.tooltipText,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                repeat(columns - rowCells.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(28.dp))
            }

            if (state.showStatusDistribution) {
                item {
                    Text(
                        text = stringResource(R.string.manga_status_distribution),
                        style = sectionTitleStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                }
                item {
                    StatsHorizontalBars(bars = state.statusDistribution)
                    Spacer(Modifier.height(28.dp))
                }
            }

            if (state.showScoreDistribution) {
                item {
                    Text(
                        text = stringResource(R.string.manga_score_distribution),
                        style = sectionTitleStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                }
                item {
                    StatsHorizontalBars(bars = state.scoreDistribution)
                    Spacer(Modifier.height(28.dp))
                }
            }
        }
    }
}

@Composable
private fun StatsValueCell(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    showStar: Boolean = false,
    tooltipText: String? = null,
) {
    val content: @Composable () -> Unit = {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = value,
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                if (showStar) {
                    Icon(
                        painter = painterResource(R.drawable.ic_star_12dp),
                        contentDescription = stringResource(R.string.mean_tracking_score),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier =
                            Modifier
                                .padding(start = 3.dp)
                                .size(12.dp),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
    Box(modifier = modifier) {
        if (tooltipText != null) {
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                tooltip = { PlainTooltip { Text(tooltipText) } },
                state = rememberTooltipState(),
            ) {
                content()
            }
        } else {
            content()
        }
    }
}
