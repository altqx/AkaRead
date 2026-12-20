package eu.kanade.tachiyomi.ui.more.stats.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun StatsHorizontalBars(
    bars: List<StatsBarUi>,
    modifier: Modifier = Modifier,
    onBarClick: ((Int) -> Unit)? = null,
) {
    val maxValue = bars.maxOfOrNull { it.value } ?: 0f
    Column(modifier = modifier.fillMaxWidth()) {
        bars.forEachIndexed { index, bar ->
            val fraction =
                when {
                    maxValue <= 0f -> 0f
                    bar.value <= 0f -> 0f
                    else -> (bar.value / maxValue).coerceIn(0.02f, 1f)
                }
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .then(
                            if (onBarClick != null && bar.dayIndex != null) {
                                Modifier.clickable { onBarClick(bar.dayIndex) }
                            } else {
                                Modifier
                            },
                        ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = bar.label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (bar.selected) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(0.32f),
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier =
                        Modifier
                            .weight(0.48f)
                            .height(18.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))
                            .then(
                                if (bar.selected) {
                                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp))
                                } else {
                                    Modifier
                                },
                            ),
                ) {
                    if (fraction > 0f) {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth(fraction)
                                    .height(18.dp)
                                    .background(
                                        bar.colorArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.primary,
                                        RoundedCornerShape(4.dp),
                                    ),
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = bar.valueText,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (bar.selected) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(0.20f),
                )
            }
            if (index != bars.lastIndex) {
                Spacer(Modifier.height(2.dp))
            }
        }
    }
}
