package eu.kanade.tachiyomi.presentation.reader

import android.content.res.Configuration
import androidx.annotation.ColorRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.reader.viewer.ViewerNavigation
import eu.kanade.tachiyomi.util.compose.AppComposeTheme

enum class ReaderNavRegion(
    @StringRes val nameRes: Int,
    @ColorRes val colorRes: Int,
) {
    Menu(R.string.menu, R.color.navigation_menu),
    Previous(R.string.previous, R.color.navigation_prev),
    Next(R.string.next, R.color.navigation_next),
    Left(R.string.left, R.color.navigation_next),
    Right(R.string.right, R.color.navigation_prev),
}

data class ReaderNavRegionRect(
    val region: ReaderNavRegion,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

enum class ReaderNavMode(
    val prefValue: Int,
) {
    L(1),
    Kindlish(2),
    Edge(3),
    RightAndLeft(4),
    Disabled(5),
    ;

    fun regions(): List<ReaderNavRegionRect> =
        when (this) {
            L ->
                listOf(
                    ReaderNavRegionRect(ReaderNavRegion.Previous, 0f, 0.33f, 0.33f, 0.66f),
                    ReaderNavRegionRect(ReaderNavRegion.Previous, 0f, 0f, 1f, 0.33f),
                    ReaderNavRegionRect(ReaderNavRegion.Next, 0.66f, 0.33f, 1f, 0.66f),
                    ReaderNavRegionRect(ReaderNavRegion.Next, 0f, 0.66f, 1f, 1f),
                )
            Kindlish ->
                listOf(
                    ReaderNavRegionRect(ReaderNavRegion.Next, 0.33f, 0.33f, 1f, 1f),
                    ReaderNavRegionRect(ReaderNavRegion.Previous, 0f, 0.33f, 0.33f, 1f),
                )
            Edge ->
                listOf(
                    ReaderNavRegionRect(ReaderNavRegion.Next, 0f, 0f, 0.33f, 1f),
                    ReaderNavRegionRect(ReaderNavRegion.Previous, 0.33f, 0.66f, 0.66f, 1f),
                    ReaderNavRegionRect(ReaderNavRegion.Next, 0.66f, 0f, 1f, 1f),
                )
            RightAndLeft ->
                listOf(
                    ReaderNavRegionRect(ReaderNavRegion.Left, 0f, 0f, 0.33f, 1f),
                    ReaderNavRegionRect(ReaderNavRegion.Right, 0.66f, 0f, 1f, 1f),
                )
            Disabled -> emptyList()
        }

    companion object {
        fun fromPrefValue(
            value: Int,
            defaultMode: ReaderNavMode,
        ): ReaderNavMode =
            when (value) {
                1 -> L
                2 -> Kindlish
                3 -> Edge
                4 -> RightAndLeft
                5 -> Disabled
                else -> defaultMode
            }
    }
}

internal fun ReaderNavRegionRect.inverted(invertMode: ViewerNavigation.TappingInvertMode): ReaderNavRegionRect {
    val horizontal = invertMode.shouldInvertHorizontal
    val vertical = invertMode.shouldInvertVertical
    return when {
        horizontal && vertical ->
            copy(
                left = 1f - right,
                top = 1f - bottom,
                right = 1f - left,
                bottom = 1f - top,
            )
        vertical -> copy(top = 1f - bottom, bottom = 1f - top)
        horizontal -> copy(left = 1f - right, right = 1f - left)
        else -> this
    }
}

@Composable
fun ReaderNavOverlay(
    mode: ReaderNavMode?,
    onRegionTap: (ReaderNavRegion) -> Unit,
    modifier: Modifier = Modifier,
    invertMode: ViewerNavigation.TappingInvertMode = ViewerNavigation.TappingInvertMode.NONE,
    showMenuRegionTopFraction: Float = 0.05f,
    showCenterMenuIndicator: Boolean = true,
) {
    if (mode == null || mode == ReaderNavMode.Disabled) {
        Box(modifier = modifier)
        return
    }
    val regions = mode.regions().map { it.inverted(invertMode) }
    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .clickable { onRegionTap(ReaderNavRegion.Menu) },
        )
        if (showMenuRegionTopFraction > 0f) {
            val fraction = showMenuRegionTopFraction.coerceIn(0f, 1f)
            RegionBox(
                rect = ReaderNavRegionRect(ReaderNavRegion.Menu, 0f, 0f, 1f, fraction),
                onClick = { onRegionTap(ReaderNavRegion.Menu) },
            )
        }
        regions.forEach { rect ->
            RegionBox(rect = rect, onClick = { onRegionTap(rect.region) })
        }
        if (showCenterMenuIndicator) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.55f),
                modifier = Modifier.align(Alignment.Center),
            ) {
                Text(
                    text = stringResource(R.string.menu),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun BoxWithConstraintsScope.RegionBox(
    rect: ReaderNavRegionRect,
    onClick: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .offset(x = maxWidth * rect.left, y = maxHeight * rect.top)
                .width(maxWidth * (rect.right - rect.left))
                .height(maxHeight * (rect.bottom - rect.top))
                .background(colorResource(rect.region.colorRes))
                .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(rect.region.nameRes),
            color = Color.White,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            style =
                TextStyle(
                    shadow = Shadow(color = Color.Black, blurRadius = 8f),
                ),
        )
    }
}

@Preview(name = "Reader nav overlay", showBackground = true)
@Composable
private fun ReaderNavOverlayPreview() {
    AppComposeTheme {
        Box(modifier = Modifier.fillMaxSize()) {
            ReaderNavOverlay(mode = ReaderNavMode.L, onRegionTap = {})
        }
    }
}

@Preview(name = "Reader nav overlay (Night)", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ReaderNavOverlayNightPreview() {
    AppComposeTheme {
        Box(modifier = Modifier.fillMaxSize()) {
            ReaderNavOverlay(mode = ReaderNavMode.Kindlish, onRegionTap = {})
        }
    }
}
