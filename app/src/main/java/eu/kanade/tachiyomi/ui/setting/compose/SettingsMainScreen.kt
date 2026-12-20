package eu.kanade.tachiyomi.ui.setting.compose

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

data class SettingsMainEntry(
    @StringRes val titleRes: Int,
    @DrawableRes val iconRes: Int,
    val onClick: () -> Unit,
)

@Composable
fun SettingsMainScreen(
    entries: List<SettingsMainEntry>,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    twoPane: Boolean = false,
    selectedTitleRes: Int? = null,
    listPaneWidth: Dp = 280.dp,
    detailTitle: String? = null,
    detailContent: (@Composable () -> Unit)? = null,
) {
    val listState = rememberLazyListState()
    val keyToIndex =
        remember(entries) {
            buildMap {
                entries.forEachIndexed { index, entry ->
                    put(entry.titleRes.toString(), index)
                }
            }
        }
    val highlightedKey = rememberScrollToKeyEffect(listState, keyToIndex)
    val highlightedBackground = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)

    if (!twoPane || detailContent == null) {
        LazyColumn(
            state = listState,
            modifier = modifier.fillMaxSize(),
            contentPadding = contentPadding,
        ) {
            items(entries, key = { it.titleRes }) { entry ->
                ClickPreferenceRow(
                    modifier =
                        if (highlightedKey == entry.titleRes.toString()) {
                            Modifier.background(highlightedBackground)
                        } else {
                            Modifier
                        },
                    title = stringResource(entry.titleRes),
                    icon = painterResource(entry.iconRes),
                    onClick = entry.onClick,
                )
            }
        }
        return
    }

    val topPadding = contentPadding.calculateTopPadding()
    val bottomPadding = contentPadding.calculateBottomPadding()

    Row(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier =
                Modifier
                    .width(listPaneWidth)
                    .fillMaxHeight(),
            contentPadding =
                PaddingValues(
                    start = 12.dp,
                    end = 8.dp,
                    top = topPadding + 4.dp,
                    bottom = bottomPadding + 8.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(entries, key = { it.titleRes }) { entry ->
                val selected = entry.titleRes == selectedTitleRes
                val highlighted = highlightedKey == entry.titleRes.toString()
                val shape = RoundedCornerShape(16.dp)
                val containerColor =
                    when {
                        highlighted -> highlightedBackground
                        selected -> MaterialTheme.colorScheme.secondaryContainer
                        else -> Color.Transparent
                    }
                val contentColor =
                    if (selected) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                Surface(
                    shape = shape,
                    color = containerColor,
                    contentColor = contentColor,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(shape)
                                .clickable(onClick = entry.onClick)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(entry.iconRes),
                            contentDescription = null,
                            tint =
                                if (selected) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = stringResource(entry.titleRes),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(
                        start = 4.dp,
                        end = 16.dp,
                        top = topPadding + 4.dp,
                        bottom = bottomPadding + 12.dp,
                    ),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (!detailTitle.isNullOrBlank()) {
                    Text(
                        text = detailTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 16.dp),
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    )
                }
                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                ) {
                    detailContent()
                }
            }
        }
    }
}
