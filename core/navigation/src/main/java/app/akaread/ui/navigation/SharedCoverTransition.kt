package app.akaread.ui.navigation

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.staticCompositionLocalOf
import kotlin.math.pow

enum class CoverTransitionOrigin {
    Library,
    Recents,
    Browse,
    GlobalSearch,
    Related,
}

data class SeriesCoverSharedKey(
    val seriesId: Long,
    val origin: CoverTransitionOrigin,
)

val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }
val LocalSharedAnimatedVisibilityScope = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

data class PredictiveBackLayerTransform(
    val active: Boolean,
    val foregroundScale: Float,
    val foregroundTranslationXPx: Float,
    val foregroundTranslationYPx: Float,
    val foregroundCornerRadiusDp: Float,
    val foregroundAlpha: Float,
    val peekScale: Float,
    val peekTranslationXPx: Float,
    val peekScrimAlpha: Float,
)

object PredictiveBackGeometry {
    const val EDGE_LEFT = 0
    const val EDGE_RIGHT = 1

    fun compute(
        progress: Float,
        swipeEdge: Int,
        touchY: Float,
        widthPx: Float,
        heightPx: Float,
        density: Float,
    ): PredictiveBackLayerTransform {
        val raw = progress.coerceIn(0f, 1f)
        if (raw <= 0.001f) {
            return PredictiveBackLayerTransform(
                active = false,
                foregroundScale = 1f,
                foregroundTranslationXPx = 0f,
                foregroundTranslationYPx = 0f,
                foregroundCornerRadiusDp = 0f,
                foregroundAlpha = 1f,
                peekScale = 1f,
                peekTranslationXPx = 0f,
                peekScrimAlpha = 0f,
            )
        }
        val eased = 1f - (1f - raw).pow(2f)
        val dir = if (swipeEdge == EDGE_RIGHT) -1f else 1f
        val normalizedY =
            if (heightPx > 0f) {
                (touchY / heightPx).coerceIn(0f, 1f) - 0.5f
            } else {
                0f
            }
        return PredictiveBackLayerTransform(
            active = true,
            foregroundScale = 1f - 0.10f * eased,
            foregroundTranslationXPx = dir * widthPx * 0.08f * eased,
            foregroundTranslationYPx = normalizedY * (28f * density) * eased,
            foregroundCornerRadiusDp = 28f * eased,
            foregroundAlpha = 1f - 0.08f * eased,
            peekScale = 0.96f + 0.04f * eased,
            peekTranslationXPx = -dir * widthPx * 0.05f * (1f - eased),
            peekScrimAlpha = 0.24f * (1f - eased),
        )
    }
}
