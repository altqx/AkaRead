package eu.kanade.tachiyomi.presentation.reader

import android.content.res.Configuration
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.reader.AutoScrollSpeed
import eu.kanade.tachiyomi.util.compose.AppComposeTheme

@Composable
fun ReaderAutoScrollControls(
    isPlaying: Boolean,
    speed: Float,
    onPlayPauseClick: () -> Unit,
    onSpeedChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    speedRange: ClosedFloatingPointRange<Float> = AutoScrollSpeed.SPEED_RANGE,
    steps: Int = AutoScrollSpeed.SLIDER_STEPS,
    enabled: Boolean = true,
) {
    val clampedSpeed = AutoScrollSpeed.clamp(speed).coerceIn(speedRange)
    Surface(
        shape = RoundedCornerShape(50),
        color = readerChromeContainerColor(),
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 6.dp,
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            IconButton(onClick = onPlayPauseClick, enabled = enabled) {
                Icon(
                    painter =
                        painterResource(
                            if (isPlaying) R.drawable.ic_pause_24dp else R.drawable.ic_play_arrow_24dp,
                        ),
                    contentDescription =
                        stringResource(
                            if (isPlaying) R.string.pause_auto_scroll else R.string.start_auto_scroll,
                        ),
                    tint =
                        if (isPlaying) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                )
            }
            Slider(
                value = clampedSpeed,
                onValueChange = { onSpeedChange(AutoScrollSpeed.snapToStep(it)) },
                enabled = enabled,
                valueRange = speedRange,
                steps = steps,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = AutoScrollSpeed.formatSpeed(clampedSpeed),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(48.dp),
            )
        }
    }
}

@Preview(name = "Auto scroll controls", showBackground = true)
@Composable
private fun ReaderAutoScrollControlsPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            ReaderAutoScrollControls(
                isPlaying = false,
                speed = 1.5f,
                onPlayPauseClick = {},
                onSpeedChange = {},
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
            )
        }
    }
}

@Preview(name = "Auto scroll controls (Night)", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ReaderAutoScrollControlsNightPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            ReaderAutoScrollControls(
                isPlaying = true,
                speed = 1f,
                onPlayPauseClick = {},
                onSpeedChange = {},
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
            )
        }
    }
}
