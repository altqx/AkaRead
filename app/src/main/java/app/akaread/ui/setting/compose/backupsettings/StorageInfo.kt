package app.akaread.ui.setting.compose.backupsettings

import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.ui.setting.compose.PreferenceValuePill
import app.akaread.ui.setting.compose.rememberSettingsSurfacePalette
import kotlin.math.roundToInt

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
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        usages.forEach { usage ->
            StorageUsageCard(usage = usage)
        }
    }
}

@Composable
fun StorageUsageCard(
    usage: StorageUsage,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(18.dp),
) {
    val context = LocalContext.current
    val palette = rememberSettingsSurfacePalette()
    val availableText =
        remember(usage.availableBytes) {
            Formatter.formatFileSize(context, usage.availableBytes.coerceAtLeast(0L))
        }
    val totalText =
        remember(usage.totalBytes) {
            Formatter.formatFileSize(context, usage.totalBytes.coerceAtLeast(0L))
        }
    val usedPercent = (usage.usedFraction * 100f).roundToInt()

    Surface(
        shape = shape,
        color = palette.card,
        border = palette.cardBorder?.let { BorderStroke(1.dp, it) },
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = usage.path,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                PreferenceValuePill(text = "$usedPercent%")
            }
            LinearWavyProgressIndicator(
                progress = { usage.usedFraction },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
            Text(
                text = stringResource(R.string.available_disk_space_info, availableText, totalText),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
