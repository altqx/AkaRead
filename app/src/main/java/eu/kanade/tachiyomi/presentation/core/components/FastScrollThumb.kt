package eu.kanade.tachiyomi.presentation.core.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isFinite

@Composable
fun FastScrollThumb(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier) {
        val thumbHeight = 56.dp
        val clampedProgress = if (progress.isNaN()) 0f else progress.coerceIn(0f, 1f)
        val offsetY =
            if (maxHeight.isFinite) {
                (maxHeight - thumbHeight).coerceAtLeast(0.dp) * clampedProgress
            } else {
                0.dp
            }
        Box(
            modifier =
                Modifier
                    .offset(y = offsetY)
                    .width(6.dp)
                    .height(thumbHeight)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)),
        )
    }
}
