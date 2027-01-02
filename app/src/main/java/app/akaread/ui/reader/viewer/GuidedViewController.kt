package app.akaread.ui.reader.viewer

import android.graphics.Bitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class GuidedViewState(
    val pageIndex: Int = -1,
    val pageWidth: Int = 0,
    val pageHeight: Int = 0,
    val panels: List<PanelRect> = emptyList(),
    val currentPanelIndex: Int = 0,
    val readingDirection: PanelReadingDirection = PanelReadingDirection.RTL,
    val activeMask: EinkPanelMask? = null,
) {
    val activePanel: PanelRect?
        get() = panels.getOrNull(currentPanelIndex)

    val hasPanels: Boolean
        get() = panels.isNotEmpty()

    val hasNextPanel: Boolean
        get() = currentPanelIndex in 0 until panels.lastIndex

    val hasPreviousPanel: Boolean
        get() = currentPanelIndex > 0 && panels.isNotEmpty()
}

class GuidedViewController {
    private val lock = Any()
    private val _state = MutableStateFlow(GuidedViewState())
    val state: StateFlow<GuidedViewState> = _state.asStateFlow()

    val current: GuidedViewState
        get() = _state.value

    fun analyzeBitmap(
        pageIndex: Int,
        bitmap: Bitmap,
        config: GuidedViewConfig = GuidedViewConfig(),
    ): GuidedViewState {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            reset()
            return _state.value
        }
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        return analyzePixels(
            pageIndex = pageIndex,
            argbPixels = pixels,
            width = width,
            height = height,
            config = config,
        )
    }

    fun analyzePixels(
        pageIndex: Int,
        argbPixels: IntArray,
        width: Int,
        height: Int,
        config: GuidedViewConfig = GuidedViewConfig(),
    ): GuidedViewState {
        val detected = GuidedViewPanelDetector.detectPanels(argbPixels, width, height, config)
        val ordered = GuidedViewPanelDetector.sortReadingOrder(detected, config.readingDirection)
        val firstMask =
            ordered.firstOrNull()?.let { panel ->
                GuidedViewPanelDetector.buildEinkPanelMask(panel, width, height)
            }
        val updated =
            GuidedViewState(
                pageIndex = pageIndex,
                pageWidth = width,
                pageHeight = height,
                panels = ordered,
                currentPanelIndex = 0,
                readingDirection = config.readingDirection,
                activeMask = firstMask,
            )
        synchronized(lock) {
            _state.value = updated
        }
        return updated
    }

    fun setReadingDirection(direction: PanelReadingDirection): GuidedViewState =
        synchronized(lock) {
            val snapshot = _state.value
            if (snapshot.panels.isEmpty() || snapshot.readingDirection == direction) {
                return snapshot
            }
            val ordered = GuidedViewPanelDetector.sortReadingOrder(snapshot.panels, direction)
            val mask =
                ordered.firstOrNull()?.let { panel ->
                    GuidedViewPanelDetector.buildEinkPanelMask(panel, snapshot.pageWidth, snapshot.pageHeight)
                }
            val updated =
                snapshot.copy(
                    panels = ordered,
                    currentPanelIndex = 0,
                    readingDirection = direction,
                    activeMask = mask,
                )
            _state.value = updated
            updated
        }

    fun nextPanel(): PanelRect? =
        synchronized(lock) {
            val snapshot = _state.value
            if (!snapshot.hasNextPanel) return null
            val nextIndex = snapshot.currentPanelIndex + 1
            val panel = snapshot.panels[nextIndex]
            val mask = GuidedViewPanelDetector.buildEinkPanelMask(panel, snapshot.pageWidth, snapshot.pageHeight)
            _state.value = snapshot.copy(currentPanelIndex = nextIndex, activeMask = mask)
            panel
        }

    fun previousPanel(): PanelRect? =
        synchronized(lock) {
            val snapshot = _state.value
            if (!snapshot.hasPreviousPanel) return null
            val prevIndex = snapshot.currentPanelIndex - 1
            val panel = snapshot.panels[prevIndex]
            val mask = GuidedViewPanelDetector.buildEinkPanelMask(panel, snapshot.pageWidth, snapshot.pageHeight)
            _state.value = snapshot.copy(currentPanelIndex = prevIndex, activeMask = mask)
            panel
        }

    fun selectPanel(index: Int): PanelRect? =
        synchronized(lock) {
            val snapshot = _state.value
            val panel = snapshot.panels.getOrNull(index) ?: return null
            val mask = GuidedViewPanelDetector.buildEinkPanelMask(panel, snapshot.pageWidth, snapshot.pageHeight)
            _state.value = snapshot.copy(currentPanelIndex = index, activeMask = mask)
            panel
        }

    fun currentMask(): EinkPanelMask? = _state.value.activeMask

    fun reset() {
        synchronized(lock) {
            _state.value = GuidedViewState()
        }
    }
}
