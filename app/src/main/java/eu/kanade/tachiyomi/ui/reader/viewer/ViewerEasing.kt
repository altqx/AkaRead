package eu.kanade.tachiyomi.ui.reader.viewer

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

class ViewerEasing(
    private val onScroll: ((Int) -> Unit)? = null,
    private val onZoom: ((Float) -> Unit)? = null,
) {
    private var pendingScroll = 0f
    private var pendingZoom = 1f
    private var job: Job? = null

    fun scrollBy(
        distance: Float,
        scope: CoroutineScope,
    ) {
        pendingScroll += distance
        ease(scope)
    }

    fun zoomBy(
        factor: Float,
        scope: CoroutineScope,
    ) {
        pendingZoom *= factor
        ease(scope)
    }

    private fun ease(scope: CoroutineScope) {
        if (job?.isActive == true) return
        job =
            scope.launch {
                try {
                    while (abs(pendingZoom - 1f) > 0.001f || abs(pendingScroll) >= 1f) {
                        awaitFrame()
                        val zoomStep = pendingZoom.pow(EASE_SHARE)
                        pendingZoom /= zoomStep
                        if (zoomStep != 1f) onZoom?.invoke(zoomStep)

                        val scrollPx = (pendingScroll * EASE_SHARE).roundToInt()
                        if (scrollPx != 0) {
                            pendingScroll -= scrollPx
                            onScroll?.invoke(scrollPx)
                        } else if (abs(pendingScroll) >= 1f) {
                            val singlePx = if (pendingScroll > 0f) 1 else -1
                            pendingScroll -= singlePx
                            onScroll?.invoke(singlePx)
                        } else {
                            pendingScroll = 0f
                        }
                    }
                    if (pendingZoom != 1f) onZoom?.invoke(pendingZoom)
                } finally {
                    pendingZoom = 1f
                    pendingScroll = 0f
                }
            }
    }
}

const val WHEEL_ZOOM_FACTOR = 1.25f
private const val EASE_SHARE = 0.35f
