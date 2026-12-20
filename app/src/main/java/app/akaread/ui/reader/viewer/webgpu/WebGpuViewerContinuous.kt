package app.akaread.ui.reader.viewer.webgpu

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ca.mpreg.webgpuviewer.viewer.ImagePage
import ca.mpreg.webgpuviewer.viewer.ImageViewerContinuous
import ca.mpreg.webgpuviewer.viewer.ImageViewerContinuousState
import app.akaread.ui.reader.ReaderActivity
import app.akaread.ui.reader.model.ReaderPage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max

private const val SCROLL_END_DELAY_MS = 100L

class WebGpuViewerContinuous(
    activity: ReaderActivity,
    val useGap: Boolean = false,
) : WebGpuViewer(
        activity = activity,
        isReversed = false,
        isVertical = true,
        viewerState = ImageViewerContinuousState(),
    ) {
    override val isContinuous: Boolean = true

    override fun hasVisibleMargins(): Boolean = useGap

    override val supportsContinuousAutoScroll: Boolean = true

    override val preloadAhead: Int
        get() = max(3, state.pagesBelow)

    override val preloadBehind: Int
        get() = max(2, state.pagesAbove)

    override val cacheSize: Int
        get() = 2 + 2 * max(4, state.pagesAbove + state.pagesBelow)

    private val state: ImageViewerContinuousState
        get() = viewerState as ImageViewerContinuousState

    private var scrollEnd: Job? = null

    @Volatile
    private var wasAtEdge: Boolean? = null

    @Volatile
    private var lastReadThrough: ImagePage? = null

    init {
        state.backgroundColor = readerBackgroundColor()
        if (useGap) {
            state.pageGap = 0.02f
        }

        state.onViewport = { readThrough ->
            val pageChanged = readThrough !== lastReadThrough
            if (pageChanged) {
                lastReadThrough = readThrough
                readThrough?.let { select(it) }
            }

            val page0 = state.getPage(0)
            val edge =
                (page0 is TransitionPage && page0.prevChapter == null) ||
                    (readThrough is TransitionPage && readThrough.nextChapter == null)

            val first = wasAtEdge == null
            val edgeChanged = edge != wasAtEdge
            wasAtEdge = edge
            if (edge) {
                if (edgeChanged) scope.launch { host.showMenu() }
            } else if (!first && (edgeChanged || pageChanged) && !activity.isScrollingThroughPagesOrChapters) {
                scope.launch { host.hideMenu() }
            }
        }
    }

    @Composable
    override fun Content(modifier: Modifier) {
        ImageViewerContinuous(modifier = modifier, state = state)
    }

    override fun scrollByPixels(dy: Int) {
        state.isPanning = true
        state.scrollBy(dy.toFloat())
        state.invalidate()
        scrollEnd?.cancel()
        scrollEnd =
            scope.launch {
                delay(SCROLL_END_DELAY_MS)
                state.isPanning = false
                state.invalidate()
            }
    }

    private fun select(imagePage: ImagePage) {
        val page = readerPageFor(imagePage) ?: return
        scope.launch { host.onPageSelected(page, hasExtraPage = false) }
    }

    private fun readerPageFor(imagePage: ImagePage): ReaderPage? {
        if (imagePage is TransitionPage) return imagePage.prevChapter?.pages?.lastOrNull()
        return (viewerPageFor(imagePage) as? ViewerReaderPage)?.page
    }

    override fun destroy() {
        scrollEnd?.cancel()
        state.onViewport = null
        lastReadThrough = null
        wasAtEdge = null
        super.destroy()
    }

    private fun scrollByHalfPage(direction: Int) {
        state.animateScroll(direction * state.height / 2f)
    }

    override fun moveRight() = scrollByHalfPage(1)

    override fun moveLeft() = scrollByHalfPage(-1)

    override fun moveToPage(
        page: ReaderPage,
        animated: Boolean,
    ) {
        super.moveToPage(page, animated)
        wasAtEdge = null
        lastReadThrough = null
        state.resetScroll()
    }

    override fun animateTurn(
        direction: Int,
        fromSpread: ImagePage,
    ) {
        state.animateSlideIn(direction)
    }
}
