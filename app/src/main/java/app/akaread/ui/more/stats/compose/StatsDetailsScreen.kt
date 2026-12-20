package app.akaread.ui.more.stats.compose

import android.widget.ImageView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.akaread.R
import android.graphics.Color as AndroidColor

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StatsDetailsScreen(
    state: StatsDetailsUiState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onChipClick: (StatsFilterKind) -> Unit = {},
    onChipClear: (StatsFilterKind) -> Unit = {},
    onClearFiltersClick: () -> Unit = {},
    onSortClick: () -> Unit = {},
    onItemClick: (Long?, String?) -> Unit = { _, _ -> },
    onChartBarClick: (Int) -> Unit = {},
    onPreviousPeriodClick: () -> Unit = {},
    onNextPeriodClick: () -> Unit = {},
    onDateTextClick: () -> Unit = {},
) {
    val listState = rememberLazyListState()
    LaunchedEffect(state.scrollResetToken) {
        if (state.scrollResetToken > 0 && state.items.isNotEmpty()) {
            listState.scrollToItem(0)
        }
    }

    val topPadding = contentPadding.calculateTopPadding()
    val bottomPadding = contentPadding.calculateBottomPadding()

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        BoxWithConstraints(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(top = topPadding),
        ) {
            val isLandscape = maxWidth > maxHeight

            Column(modifier = Modifier.fillMaxSize()) {
                StatsFiltersRow(
                    state = state,
                    isLandscape = isLandscape,
                    onChipClick = onChipClick,
                    onChipClear = onChipClear,
                    onClearFiltersClick = onClearFiltersClick,
                    onSortClick = onSortClick,
                )
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        state.hasNoData && !state.isLoading -> {
                            StatsEmptyContent()
                        }
                        isLandscape -> {
                            Row(modifier = Modifier.fillMaxSize()) {
                                Column(
                                    modifier =
                                        Modifier
                                            .weight(0.4f)
                                            .fillMaxHeight()
                                            .verticalScroll(rememberScrollState())
                                            .padding(start = 12.dp, top = 8.dp, end = 12.dp, bottom = bottomPadding + 8.dp),
                                ) {
                                    StatsChartSection(
                                        state = state,
                                        showSortInHeader = false,
                                        onSortClick = onSortClick,
                                        onChartBarClick = onChartBarClick,
                                        onPreviousPeriodClick = onPreviousPeriodClick,
                                        onNextPeriodClick = onNextPeriodClick,
                                        onDateTextClick = onDateTextClick,
                                    )
                                }
                                LazyColumn(
                                    state = listState,
                                    contentPadding = PaddingValues(bottom = bottomPadding),
                                    modifier =
                                        Modifier
                                            .weight(0.6f)
                                            .fillMaxHeight(),
                                ) {
                                    itemsIndexed(
                                        state.items,
                                        key = { index, item -> "$index-${item.id ?: item.label}" },
                                    ) { _, item ->
                                        StatsDetailsItemCard(
                                            item = item,
                                            onClick = { onItemClick(item.id, item.clickLabel) },
                                        )
                                    }
                                }
                            }
                        }
                        else -> {
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(bottom = bottomPadding),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                item {
                                    StatsChartSection(
                                        state = state,
                                        showSortInHeader = true,
                                        onSortClick = onSortClick,
                                        onChartBarClick = onChartBarClick,
                                        onPreviousPeriodClick = onPreviousPeriodClick,
                                        onNextPeriodClick = onNextPeriodClick,
                                        onDateTextClick = onDateTextClick,
                                    )
                                }
                                itemsIndexed(
                                    state.items,
                                    key = { index, item -> "$index-${item.id ?: item.label}" },
                                ) { _, item ->
                                    StatsDetailsItemCard(
                                        item = item,
                                        onClick = { onItemClick(item.id, item.clickLabel) },
                                    )
                                }
                            }
                        }
                    }

                    if (state.isLoading) {
                        LoadingIndicator(
                            modifier =
                                Modifier
                                    .align(Alignment.Center)
                                    .size(75.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatsEmptyContent() {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_heart_off_24dp),
            contentDescription = null,
            modifier = Modifier.size(48.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.no_data_for_filters),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun StatsFiltersRow(
    state: StatsDetailsUiState,
    isLandscape: Boolean,
    onChipClick: (StatsFilterKind) -> Unit,
    onChipClear: (StatsFilterKind) -> Unit,
    onClearFiltersClick: () -> Unit,
    onSortClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier =
                Modifier
                    .weight(1f, fill = false)
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 12.dp, end = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (state.showClearFilters) {
                Box(
                    modifier =
                        Modifier
                            .size(40.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                            .clickable { onClearFiltersClick() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.clear_filters),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            state.chips.forEach { chip ->
                StatsFilterChip(
                    chip = chip,
                    onClick = { onChipClick(chip.kind) },
                    onClear = { onChipClear(chip.kind) },
                )
            }
        }

        if (isLandscape && state.showSort) {
            Row(
                modifier =
                    Modifier
                        .padding(end = 12.dp)
                        .clickable { onSortClick() },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = state.sortText,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                )
                Spacer(Modifier.width(6.dp))
                Icon(
                    painter = painterResource(R.drawable.ic_sort_24dp),
                    contentDescription = stringResource(R.string.sort_by),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun StatsFilterChip(
    chip: StatsFilterChipUi,
    onClick: () -> Unit,
    onClear: () -> Unit,
) {
    val containerColor =
        if (chip.active) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surface
        }
    val contentColor =
        if (chip.active) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurface
        }
    Row(
        modifier =
            Modifier
                .background(containerColor, RoundedCornerShape(8.dp))
                .clickable { onClick() }
                .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (chip.iconRes != null) {
            Icon(
                painter = painterResource(chip.iconRes),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = chip.label,
            color = contentColor,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
        )
        Spacer(Modifier.width(4.dp))
        if (chip.kind == StatsFilterKind.STAT || !chip.active) {
            Icon(
                imageVector = Icons.Filled.ArrowDropDown,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp),
            )
        } else {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(R.string.clear),
                tint = contentColor,
                modifier =
                    Modifier
                        .size(18.dp)
                        .clickable { onClear() },
            )
        }
    }
}

@Composable
private fun StatsChartSection(
    state: StatsDetailsUiState,
    showSortInHeader: Boolean,
    onSortClick: () -> Unit,
    onChartBarClick: (Int) -> Unit,
    onPreviousPeriodClick: () -> Unit,
    onNextPeriodClick: () -> Unit,
    onDateTextClick: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (showSortInHeader && state.showSort) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Row(
                    modifier =
                        Modifier
                            .padding(horizontal = 12.dp, vertical = 12.dp)
                            .clickable { onSortClick() },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = state.sortText,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        painter = painterResource(R.drawable.ic_sort_24dp),
                        contentDescription = stringResource(R.string.sort_by),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        state.dateRow?.let { dateRow ->
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onPreviousPeriodClick) {
                    Icon(
                        painter = painterResource(R.drawable.ic_arrow_start_24dp),
                        contentDescription = stringResource(R.string.previous),
                    )
                }
                Text(
                    text = dateRow.dateText,
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .weight(1f)
                            .clickable { onDateTextClick() }
                            .padding(vertical = 12.dp),
                )
                IconButton(onClick = onNextPeriodClick) {
                    Icon(
                        painter = painterResource(R.drawable.ic_arrow_end_24dp),
                        contentDescription = stringResource(R.string.next),
                    )
                }
            }
            if (dateRow.totalDurationText.isNotBlank()) {
                Text(
                    text = dateRow.totalDurationText,
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                )
            }
        }

        val bars = state.chartBars
        if (!bars.isNullOrEmpty()) {
            StatsHorizontalBars(
                bars = bars,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                onBarClick = if (state.chartBarsClickable) onChartBarClick else null,
            )
        }
    }
}

@Composable
private fun StatsDetailsItemCard(
    item: StatsDetailsItemUi,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 4.dp, end = 12.dp, bottom = 8.dp),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (item.rankText != null) {
                    Box(
                        modifier =
                            Modifier
                                .size(36.dp)
                                .background(Color(0xFFE5C07B), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = item.rankText,
                            color = Color.Black,
                            style = MaterialTheme.typography.labelMedium,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                }

                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val hasIcon = item.iconRes != null || item.iconDrawable != null
                    if (hasIcon) {
                        StatsItemLogo(item = item)
                        Spacer(Modifier.width(6.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.label,
                            color = item.colorArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.onBackground,
                            style = MaterialTheme.typography.labelLarge,
                        )
                        if (!item.subLabel.isNullOrBlank()) {
                            Text(
                                text = item.subLabel,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(top = 5.dp),
                            )
                        }
                    }
                }

                if (item.showMeanScore) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = item.meanScoreText,
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                        )
                        if (item.showStar) {
                            Icon(
                                painter = painterResource(R.drawable.ic_star_12dp),
                                contentDescription = stringResource(R.string.mean_tracking_score),
                                modifier =
                                    Modifier
                                        .padding(start = 2.dp)
                                        .size(14.dp),
                            )
                        }
                    }
                }
            }

            if (item.showData) {
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    StatsDataColumn(
                        label = stringResource(R.string.count),
                        value = item.countText,
                        percentage = item.countPercentageText,
                        modifier = Modifier.weight(1f),
                    )
                    StatsDataColumn(
                        label = stringResource(R.string.chapters_read),
                        value = item.progressText,
                        percentage = item.progressPercentageText,
                        modifier = Modifier.weight(2f),
                    )
                    StatsDataColumn(
                        label = stringResource(R.string.read_duration),
                        value = item.readDurationText,
                        percentage = null,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun StatsDataColumn(
    label: String,
    value: String,
    percentage: String?,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.padding(end = 12.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.bodyMedium,
        )
        if (percentage != null) {
            Text(
                text = percentage,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun StatsItemLogo(item: StatsDetailsItemUi) {
    val bgColor = item.iconBgColorArgb?.let { Color(it) } ?: Color.Transparent
    Box(
        modifier =
            Modifier
                .size(24.dp)
                .background(bgColor, RoundedCornerShape(4.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (item.iconRes != null) {
            val padding =
                if (item.iconBgColorArgb == null || AndroidColor.alpha(item.iconBgColorArgb) == 0) {
                    0.dp
                } else {
                    2.dp
                }
            Image(
                painter = painterResource(item.iconRes),
                contentDescription = null,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(padding),
            )
        } else if (item.iconDrawable != null) {
            AndroidView(
                factory = { context ->
                    ImageView(context).apply {
                        setImageDrawable(item.iconDrawable)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                    }
                },
                update = { it.setImageDrawable(item.iconDrawable) },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
