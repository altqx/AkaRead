package eu.kanade.tachiyomi.ui.more.stats.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PlainTooltip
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
import eu.kanade.tachiyomi.R

@Composable
fun StatsOverviewScreen(
    state: StatsOverviewUiState,
    onViewDetailsClick: () -> Unit = {},
) {
    val sectionTitleStyle = MaterialTheme.typography.labelLarge
    LazyColumn(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        if (state.showDetailsButton) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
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
                modifier = Modifier.padding(bottom = 20.dp),
            )
        }

        item {
            Column {
                Row(modifier = Modifier.fillMaxWidth()) {
                    StatsValueCell(
                        value = state.totalManga.toString(),
                        label = stringResource(R.string.titles_in_library),
                        modifier = Modifier.weight(1f),
                    )
                    StatsValueCell(
                        value = state.totalChapters.toString(),
                        label = stringResource(R.string.total_chapters),
                        modifier = Modifier.weight(1f),
                    )
                    StatsValueCell(
                        value = state.chaptersRead.toString(),
                        label = stringResource(R.string.chapters_read),
                        modifier = Modifier.weight(1f),
                    )
                    StatsValueCell(
                        value = state.meanScoreText,
                        label = stringResource(R.string.mean_tracking_score),
                        showStar = state.showMeanScoreStar,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(20.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    StatsValueCell(
                        value = state.trackedManga.toString(),
                        label = stringResource(R.string.tracked_titles),
                        modifier = Modifier.weight(1f),
                    )
                    StatsValueCell(
                        value = state.globalUpdateManga.toString(),
                        label = stringResource(R.string.titles_in_global_update),
                        modifier = Modifier.weight(1f),
                    )
                    StatsValueCell(
                        value = state.chaptersDownloaded.toString(),
                        label = stringResource(R.string.downloaded_chapters),
                        modifier = Modifier.weight(1f),
                    )
                    StatsValueCell(
                        value = state.readDurationText,
                        label = stringResource(R.string.read_duration),
                        tooltipText = state.readDurationTooltip,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(20.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    StatsValueCell(
                        value = state.localManga.toString(),
                        label = stringResource(R.string.local_titles),
                        modifier = Modifier.weight(1f),
                    )
                    StatsValueCell(
                        value = state.totalTags.toString(),
                        label = stringResource(R.string.tags),
                        modifier = Modifier.weight(1f),
                    )
                    StatsValueCell(
                        value = state.sourcesCount.toString(),
                        label = stringResource(R.string.sources),
                        modifier = Modifier.weight(1f),
                    )
                    StatsValueCell(
                        value = state.trackersCount.toString(),
                        label = stringResource(R.string.trackers),
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(28.dp))
            }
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
    androidx.compose.foundation.layout.Box(modifier = modifier) {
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
