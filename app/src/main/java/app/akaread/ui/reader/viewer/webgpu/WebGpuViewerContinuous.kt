package app.akaread.ui.reader.viewer.webgpu

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ca.mpreg.webgpuviewer.viewer.ImagePage
import ca.mpreg.webgpuviewer.viewer.ImageViewerContinuous
import ca.mpreg.webgpuviewer.viewer.ImageViewerContinuousState
import app.akaread.ui.reader.ReaderActivity
import app.akaread.ui.reader.model.ReaderPage
import app.akaread.ui.reader.viewer.computeContinuousChapterProgress
import app.akaread.ui.reader.viewer.computeContinuousScrollOffsetPx
import app.akaread.ui.reader.viewer.computeContinuousSeekTarget
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private const val SCROLL_END_DELAY_MS = 100L

class WebGpuViewerContinuous(
    activity: ReaderActivity,
    val useGap: Boolean = false,
) : WebGpuViewer(
        activity = activity,
        isReversed = false,
        isVertical = true,
        isContinuous = true,
        viewerState = ImageViewerContinuousState(),
    ) {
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
            reportContinuousProgress(readThrough)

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

    override fun seekToChapterProgress(
        pages: List<ReaderPage>,
        progress: Float,
    ): Boolean {
        if (pages.isEmpty()) return false
        val target = computeContinuousSeekTarget(pages.size, progress)
        val page = pages[target.pageIndex]
        val currentReaderPage = (currentPage as? ViewerReaderPage)?.page
        if (currentReaderPage !== page) {
            moveToPage(page, animated = false)
        }
        val activeImagePage = state.getPage(0)
        val pageHeight =
            if (activeImagePage != null) {
                state.getPageHeight(activeImagePage).roundToInt().takeIf { it > 0 }
            } else {
                null
            } ?: state.height.coerceAtLeast(1)
        val targetOffset =
            computeContinuousScrollOffsetPx(
                itemHeightPx = pageHeight,
                viewportHeightPx = state.height,
                inPageFraction = target.inPageFraction,
                isLastPage = target.pageIndex == pages.lastIndex,
            ).toFloat()
        val delta = targetOffset - state.scrollY
        if (abs(delta) >= 1f) {
            state.scrollBy(delta)
            state.invalidate()
        }
        return true
    }

    private fun reportContinuousProgress(readThrough: ImagePage?) {
        val anchorPage = state.getPage(0) ?: readThrough ?: return
        val readerPage = readerPageFor(anchorPage) ?: return
        val pages = readerPage.chapter.pages ?: return
        if (pages.isEmpty()) return
        val pageHeight = state.getPageHeight(anchorPage).roundToInt()
        if (pageHeight <= 0) return
        val progress =
            computeContinuousChapterProgress(
                pageIndex = readerPage.index,
                pageCount = pages.size,
                scrollOffsetInPagePx = state.scrollY.roundToInt().coerceAtLeast(0),
                itemHeightPx = pageHeight,
                viewportHeightPx = state.height,
            )
        scope.launch { host.onContinuousProgressChanged(progress) }
    }

    override fun animateTurn(
        direction: Int,
        fromSpread: ImagePage,
    ) {
        state.animateSlideIn(direction)
    }
}
