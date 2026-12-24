package app.akaread.ui.reader.viewer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil

data class ReaderMicroStatusState(
    val visible: Boolean = false,
    val clockText: String = "",
    val batteryPercent: Int? = null,
    val batteryThresholdPercent: Int = ReaderMicroStatusMath.DEFAULT_BATTERY_THRESHOLD,
    val currentPageIndex: Int = 0,
    val pageLabel: String = "",
    val totalPages: Int = 0,
    val sessionStartPageIndex: Int = 0,
    val secondsPerPage: Float = ReaderMicroStatusMath.DEFAULT_SECONDS_PER_PAGE,
    val isRtl: Boolean = false,
    val useDarkContent: Boolean = false,
)

object ReaderMicroStatusMath {
    const val DEFAULT_BATTERY_THRESHOLD = 25
    const val DEFAULT_SECONDS_PER_PAGE = 15f
    const val MIN_SECONDS_PER_PAGE = 4f
    const val MAX_SECONDS_PER_PAGE = 120f

    fun shouldShowBattery(
        batteryPercent: Int?,
        thresholdPercent: Int = DEFAULT_BATTERY_THRESHOLD,
    ): Boolean {
        val percent = batteryPercent ?: return false
        if (percent !in 0..100) return false
        val threshold = thresholdPercent.coerceIn(0, 100)
        return percent <= threshold
    }

    fun computeProgressFraction(
        currentPageIndex: Int,
        totalPages: Int,
    ): Float {
        if (totalPages <= 1) return if (totalPages == 1) 1f else 0f
        return (currentPageIndex.toFloat() / (totalPages - 1).toFloat()).coerceIn(0f, 1f)
    }

    fun computeSessionNotchFraction(
        sessionStartPageIndex: Int,
        totalPages: Int,
    ): Float? {
        if (totalPages <= 1 || sessionStartPageIndex !in 0 until totalPages) return null
        return (sessionStartPageIndex.toFloat() / (totalPages - 1).toFloat()).coerceIn(0f, 1f)
    }

    fun estimateMinutesRemaining(
        currentPageIndex: Int,
        totalPages: Int,
        secondsPerPage: Float = DEFAULT_SECONDS_PER_PAGE,
    ): Int? {
        if (totalPages <= 0 || currentPageIndex < 0) return null
        val remainingPages = (totalPages - 1 - currentPageIndex).coerceAtLeast(0)
        if (remainingPages == 0) return 0
        val clampedPace =
            if (secondsPerPage.isFinite()) {
                secondsPerPage.coerceIn(MIN_SECONDS_PER_PAGE, MAX_SECONDS_PER_PAGE)
            } else {
                DEFAULT_SECONDS_PER_PAGE
            }
        return ceil((remainingPages * clampedPace) / 60.0).toInt().coerceAtLeast(1)
    }

    fun formatEtaLabel(minutesRemaining: Int?): String? {
        val minutes = minutesRemaining ?: return null
        return when {
            minutes <= 0 -> "<1m"
            minutes < 60 -> "${minutes}m"
            else -> {
                val hours = minutes / 60
                val rem = minutes % 60
                if (rem == 0) "${hours}h" else "${hours}h ${rem}m"
            }
        }
    }
}

@Composable
fun ReaderMicroStatusBar(
    state: ReaderMicroStatusState,
    modifier: Modifier = Modifier,
) {
    if (!state.visible || state.totalPages <= 0) return

    val fgColor = if (state.useDarkContent) Color(0xCC121212) else Color(0xCCF0F0F0)
    val trackColor = if (state.useDarkContent) Color(0x33000000) else Color(0x33FFFFFF)
    val scrimColor = if (state.useDarkContent) Color(0x88FFFFFF) else Color(0x88000000)
    val notchColor = if (state.useDarkContent) Color(0xFF1565C0) else Color(0xFFFFB74D)

    val progress = ReaderMicroStatusMath.computeProgressFraction(state.currentPageIndex, state.totalPages)
    val notch = ReaderMicroStatusMath.computeSessionNotchFraction(state.sessionStartPageIndex, state.totalPages)
    val showBattery = ReaderMicroStatusMath.shouldShowBattery(state.batteryPercent, state.batteryThresholdPercent)
    val etaLabel =
        ReaderMicroStatusMath.formatEtaLabel(
            ReaderMicroStatusMath.estimateMinutesRemaining(
                currentPageIndex = state.currentPageIndex,
                totalPages = state.totalPages,
                secondsPerPage = state.secondsPerPage,
            ),
        )
    val pageDisplay =
        state.pageLabel.ifBlank {
            "${(state.currentPageIndex + 1).coerceIn(1, state.totalPages)}/${state.totalPages}"
        }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(scrimColor)
                .windowInsetsPadding(
                    WindowInsets.navigationBars
                        .union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                ).padding(horizontal = 12.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(3.dp),
        ) {
            Canvas(modifier = Modifier.fillMaxWidth().height(3.dp)) {
                val y = size.height / 2f
                drawLine(
                    color = trackColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.5.dp.toPx(),
                )
                val fillEndX =
                    if (state.isRtl) {
                        size.width * (1f - progress)
                    } else {
                        size.width * progress
                    }
                if (state.isRtl) {
                    drawLine(
                        color = fgColor,
                        start = Offset(fillEndX, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.5.dp.toPx(),
                    )
                } else {
                    drawLine(
                        color = fgColor,
                        start = Offset(0f, y),
                        end = Offset(fillEndX, y),
                        strokeWidth = 1.5.dp.toPx(),
                    )
                }
                if (notch != null) {
                    val notchX = if (state.isRtl) size.width * (1f - notch) else size.width * notch
                    drawLine(
                        color = notchColor,
                        start = Offset(notchX, 0f),
                        end = Offset(notchX, size.height),
                        strokeWidth = 2.dp.toPx(),
                    )
                }
            }
        }
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.clockText.isNotBlank()) {
                    Text(
                        text = state.clockText,
                        color = fgColor,
                        fontSize = 10.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
                if (showBattery && state.batteryPercent != null) {
                    Text(
                        text = "${state.batteryPercent}%",
                        color = fgColor,
                        fontSize = 10.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (etaLabel != null) {
                    Text(
                        text = etaLabel,
                        color = fgColor,
                        fontSize = 10.sp,
                        lineHeight = 11.sp,
                        maxLines = 1,
                    )
                }
                Text(
                    text = pageDisplay,
                    color = fgColor,
                    fontSize = 10.sp,
                    lineHeight = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}
