package eu.kanade.tachiyomi.ui.setting.compose.backupsettings

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R

data class StorageUsage(
    val path: String,
    val availableBytes: Long,
    val totalBytes: Long,
) {
    val usedFraction: Float
        get() =
            if (totalBytes <= 0L || availableBytes < 0L) {
                0f
            } else {
                (1.0 - (availableBytes.toDouble() / totalBytes.toDouble()))
                    .toFloat()
                    .coerceIn(0f, 1f)
            }
}

@Composable
fun StorageInfo(
    usages: List<StorageUsage>,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        usages.forEach { usage ->
            StorageUsageCard(usage = usage)
        }
    }
}

@Composable
private fun StorageUsageCard(usage: StorageUsage) {
    val context = LocalContext.current
    val availableText =
        remember(usage.availableBytes) {
            Formatter.formatFileSize(context, usage.availableBytes.coerceAtLeast(0L))
        }
    val totalText =
        remember(usage.totalBytes) {
            Formatter.formatFileSize(context, usage.totalBytes.coerceAtLeast(0L))
        }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = usage.path,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            LinearProgressIndicator(
                progress = { usage.usedFraction },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                strokeCap = StrokeCap.Round,
            )
            Text(
                text = stringResource(R.string.available_disk_space_info, availableText, totalText),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
