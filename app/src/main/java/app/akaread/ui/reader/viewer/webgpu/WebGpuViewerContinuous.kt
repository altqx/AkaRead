package app.akaread.ui.reader.viewer.webgpu

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import ca.mpreg.webgpuviewer.viewer.ImagePage
import ca.mpreg.webgpuviewer.viewer.ImageViewerContinuous
import ca.mpreg.webgpuviewer.viewer.ImageViewerContinuousState
import app.akaread.ui.reader.ReaderActivity
import app.akaread.ui.reader.model.ReaderPage
import app.akaread.ui.reader.viewer.computeContinuousChapterProgress
import app.akaread.ui.reader.viewer.computeContinuousScrollOffsetPx
import app.akaread.ui.reader.viewer.computeContinuousSeekTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

private const val SCROLL_END_DELAY_MS = 100L
private const val SCROLL_STEP_FRACTION = 0.75f
private const val SCROLL_STEP_DURATION_MS = 525

private val ScrollStepEasing = Easing { fraction -> 1f - (1f - fraction).pow(5) }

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
    private data class PendingSubPageRestore(
        val chapterId: Long?,
        val pageIndex: Int,
        val fraction: Float,
    )

    override fun hasVisibleMargins(): Boolean = useGap

    override val supportsContinuousAutoScroll: Boolean = true

    override val preloadAhead: Int
        get() = max(5, state.pagesBelow)

    override val preloadBehind: Int
        get() = max(2, state.pagesAbove)

    override val cacheSize: Int
        get() = 2 + 2 * max(4, state.pagesAbove + state.pagesBelow)

    private val state: ImageViewerContinuousState
        get() = viewerState as ImageViewerContinuousState

    private var sidePaddingPercent by mutableIntStateOf(activity.preferences.webtoonSidePadding().get())
    private var containerBackgroundColor by mutableIntStateOf(readerBackgroundColor())

    private var scrollEnd: Job? = null

    @Volatile
    private var wasAtEndOfManga: Boolean? = null

    @Volatile
    private var lastReadThrough: ImagePage? = null

    @Volatile
    private var lastTopTransition: TransitionPage? = null

    @Volatile
    private var lastScrollDocY: Double? = null

    @Volatile
    private var accumulatedMenuScrollPx: Float = 0f

    @Volatile
    private var pendingSubPageRestore: PendingSubPageRestore? = null

    init {
        val bgColor = readerBackgroundColor()
        state.backgroundColor = bgColor
        state.cropBorders = cropBorders
        containerBackgroundColor = bgColor
        if (useGap) {
            state.pageGap = 0.02f
        }

        state.onViewport = { readThrough ->
            val hasPendingRestore = tryApplyPendingRestore()

            val pageChanged = readThrough !== lastReadThrough
            if (pageChanged) {
                lastReadThrough = readThrough
                readThrough?.let { select(it) }
                if (readThrough is TransitionPage) {
                    onTransitionPageActive(readThrough.prevChapter, readThrough.nextChapter)
                }
            }

            val topTransition = state.getPage(0) as? TransitionPage
            if (topTransition !== lastTopTransition) {
                lastTopTransition = topTransition
                if (topTransition != null) {
                    onTransitionPageActive(topTransition.prevChapter, topTransition.nextChapter)
                }
            }

            reportContinuousProgress(readThrough, hasPendingRestore)

            val docY = state.documentYDouble
            val prevDocY = lastScrollDocY
            lastScrollDocY = docY
            var exceededHideThreshold = false
            if (prevDocY != null && !hasPendingRestore) {
                val delta = abs(docY - prevDocY).toFloat()
                if (delta > 0f) {
                    accumulatedMenuScrollPx += delta
                    val threshold = preferences.webtoonReaderHideThreshold().get().threshold.toFloat()
                    if (accumulatedMenuScrollPx > threshold) {
                        exceededHideThreshold = true
                        accumulatedMenuScrollPx = 0f
                    }
                }
            }

            val isEndOfManga = readThrough is TransitionPage && readThrough.nextChapter == null
            val first = wasAtEndOfManga == null
            val endChanged = isEndOfManga != wasAtEndOfManga
            wasAtEndOfManga = isEndOfManga
            if (isEndOfManga) {
                if (endChanged) scope.launch { host.showMenu() }
            } else if (!first && (endChanged || pageChanged || exceededHideThreshold) && !activity.isScrollingThroughPagesOrChapters) {
                scope.launch { host.hideMenu() }
            }
        }
    }

    @Composable
    override fun Content(modifier: Modifier) {
        BoxWithConstraints(
            modifier = modifier.background(Color(containerBackgroundColor)),
        ) {
            val horizontalPadding = maxWidth * (sidePaddingPercent.coerceIn(0, 40) / 100f)
            ImageViewerContinuous(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = horizontalPadding)
                        .keepTapsWhileFlinging(),
                state = state,
            )
        }
    }

    // webgpuviewer drops the tap that lands while isFlinging is set; its own down handler still stops the motion.
    private fun Modifier.keepTapsWhileFlinging(): Modifier =
        pointerInput(state) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                state.isFlinging = false
            }
        }

    override fun onWebtoonSidePaddingChanged(sidePadding: Int) {
        sidePaddingPercent = sidePadding
    }

    override fun onBackgroundColorChanged(color: Int) {
        containerBackgroundColor = color
    }

    override fun resolveLongTapPage(): ViewerReaderPage? =
        (currentPage as? ViewerReaderPage)
            ?: (lastReadThrough?.let { viewerPageFor(it) } as? ViewerReaderPage)

    override fun isAtEndOfReader(): Boolean {
        val readThrough = lastReadThrough
        if (readThrough is TransitionPage && readThrough.nextChapter == null) return true
        val current = currentPage
        return current is ViewerTransitionPage && current.nextChapter == null
    }

    override fun isZoomedIn(): Boolean = state.scale > state.homeScale + 0.01f

    override fun applyZoomFactor(factor: Float) {
        if (state.width <= 0 || state.height <= 0) return
        val minScale = state.minScale.takeIf { it > 0f } ?: state.homeScale
        val targetScale = (state.scale * factor).coerceIn(minScale, state.maxScale)
        val maxOffsetX = (1f / state.homeScale - 1f / targetScale).coerceAtLeast(0f)
        state.scale = targetScale
        state.offsetX = state.offsetX.coerceIn(-maxOffsetX, maxOffsetX)
        state.invalidate()
    }

    override fun zoomIn() {
        applyZoomFactor(ZOOM_STEP_FACTOR)
    }

    override fun zoomOut() {
        applyZoomFactor(1f / ZOOM_STEP_FACTOR)
    }

    override fun zoomBy(rate: Float) {
        if (rate == 0f) return
        applyZoomFactor(1f + rate * 0.04f)
    }

    override fun pan(
        dxRatio: Float,
        dyRatio: Float,
    ) {
        pendingSubPageRestore = null
        val scale = state.scale
        val maxOffsetX = (1f / state.homeScale - 1f / scale).coerceAtLeast(0f)
        if (dxRatio != 0f && maxOffsetX > 0f) {
            state.offsetX = (state.offsetX - dxRatio / scale).coerceIn(-maxOffsetX, maxOffsetX)
        }
        if (dyRatio != 0f && state.height > 0) {
            state.scrollBy(dyRatio * state.height)
        }
        state.invalidate()
    }

    override fun scrollByPixels(dy: Int) {
        pendingSubPageRestore = null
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
        lastTopTransition = null
        wasAtEndOfManga = null
        lastScrollDocY = null
        accumulatedMenuScrollPx = 0f
        pendingSubPageRestore = null
        super.destroy()
    }

    private fun scrollStep(direction: Int) {
        pendingSubPageRestore = null
        val delta = direction * state.height * SCROLL_STEP_FRACTION
        val animationScope = state.scope
        if (usePageTransitions && animationScope != null) {
            animateScrollStep(delta, animationScope)
        } else {
            state.scrollBy(delta)
            state.invalidate()
        }
    }

    private fun animateScrollStep(
        delta: Float,
        animationScope: CoroutineScope,
    ) {
        state.animationJob?.cancel()
        state.animationJob =
            animationScope.launch {
                state.isFlinging = true
                try {
                    var applied = 0f
                    animate(
                        initialValue = 0f,
                        targetValue = delta,
                        animationSpec = tween(SCROLL_STEP_DURATION_MS, easing = ScrollStepEasing),
                    ) { value, _ ->
                        state.scrollBy(value - applied)
                        applied = value
                        state.invalidate()
                    }
                } finally {
                    if (state.animationJob === coroutineContext[Job]) state.isFlinging = false
                    state.invalidate()
                }
            }
    }

    override fun moveRight() = scrollStep(1)

    override fun moveLeft() = scrollStep(-1)

    override fun onChapterTargetSelected(
        targetPage: ReaderPage,
        requestedScrollFraction: Float,
    ) {
        resetContinuousTracking()
        state.resetScroll()
        val clamped = requestedScrollFraction.coerceIn(0f, 1f)
        pendingSubPageRestore =
            if (clamped > 0.001f) {
                PendingSubPageRestore(
                    chapterId = targetPage.chapter.chapter.id,
                    pageIndex = targetPage.index,
                    fraction = clamped,
                )
            } else {
                null
            }
    }

    override fun onPageDecoded(page: ViewerReaderPage) {
        val pending = pendingSubPageRestore ?: return
        if (pending.chapterId == page.page.chapter.chapter.id && pending.pageIndex == page.page.index) {
            state.invalidate()
        }
    }

    override fun moveToPage(
        page: ReaderPage,
        animated: Boolean,
    ) {
        pendingSubPageRestore = null
        resetContinuousTracking()
        state.resetScroll()
        super.moveToPage(page, animated)
        state.invalidate()
    }

    override fun restorePagePosition(
        page: ReaderPage,
        scrollFraction: Float,
    ) {
        val clamped = scrollFraction.coerceIn(0f, 1f)
        if (clamped <= 0.001f) {
            moveToPage(page, animated = false)
            return
        }
        resetContinuousTracking()
        state.resetScroll()
        pendingSubPageRestore =
            PendingSubPageRestore(
                chapterId = page.chapter.chapter.id,
                pageIndex = page.index,
                fraction = clamped,
            )
        super.moveToPage(page, animated = false)
        state.invalidate()
    }

    override fun currentSubPageScrollPosition(): Pair<Int, Float>? {
        pendingSubPageRestore?.let { pending ->
            val currId = viewerChapters?.currChapter?.chapter?.id
            if (currId == null || pending.chapterId == currId) {
                return pending.pageIndex to pending.fraction
            }
        }
        val anchor = state.getPage(0) ?: return null
        if (anchor is ImagePage.Compose) return null
        val readerPage = (viewerPageFor(anchor) as? ViewerReaderPage)?.page ?: return null
        val pages = readerPage.chapter.pages ?: return null
        if (pages.isEmpty()) return null
        val pageHeight = state.getPageHeight(anchor).roundToInt()
        if (pageHeight <= 0) return null
        val fraction =
            computeContinuousInPageFraction(
                scrollOffsetInPagePx = state.scrollY.roundToInt().coerceAtLeast(0),
                itemHeightPx = pageHeight,
                viewportHeightPx = state.height,
                isLastPage = readerPage.index == pages.lastIndex,
            )
        return readerPage.index to fraction
    }

    override fun seekToChapterProgress(
        pages: List<ReaderPage>,
        progress: Float,
    ): Boolean {
        if (pages.isEmpty()) return false
        pendingSubPageRestore = null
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
            lastScrollDocY = state.documentYDouble
            accumulatedMenuScrollPx = 0f
            state.invalidate()
        }
        return true
    }

    private fun tryApplyPendingRestore(): Boolean {
        val pending = pendingSubPageRestore ?: return false
        if (state.isPanning || state.isFlinging) {
            pendingSubPageRestore = null
            return false
        }
        if (state.width <= 0 || state.height <= 0) return true
        val anchor = state.getPage(0) ?: return true
        val viewerPage = viewerPageFor(anchor) as? ViewerReaderPage ?: return true
        if (viewerPage.page.chapter.chapter.id != pending.chapterId || viewerPage.page.index != pending.pageIndex) {
            return true
        }
        if (anchor !is ImagePage.ImageSingle || anchor is ImagePage.Compose || !anchor.isDecoded) {
            return true
        }
        val pageHeight = state.getPageHeight(anchor).roundToInt()
        if (pageHeight <= 0) return true
        val pages = viewerPage.page.chapter.pages ?: return false
        val targetOffset =
            computeContinuousScrollOffsetPx(
                itemHeightPx = pageHeight,
                viewportHeightPx = state.height,
                inPageFraction = pending.fraction,
                isLastPage = viewerPage.page.index == pages.lastIndex,
            ).toFloat()
        pendingSubPageRestore = null
        val delta = targetOffset - state.scrollY
        if (abs(delta) >= 1f) {
            state.scrollBy(delta)
            lastScrollDocY = state.documentYDouble
            accumulatedMenuScrollPx = 0f
            state.invalidate()
        }
        return false
    }

    private fun resetContinuousTracking() {
        wasAtEndOfManga = null
        lastReadThrough = null
        lastTopTransition = null
        lastScrollDocY = null
        accumulatedMenuScrollPx = 0f
    }

    private fun reportContinuousProgress(
        readThrough: ImagePage?,
        hasPendingRestore: Boolean,
    ) {
        val topPage = state.getPage(0)
        val anchorPage =
            when {
                topPage != null && topPage !is TransitionPage -> topPage
                readThrough != null && readThrough !is TransitionPage -> readThrough
                else -> topPage ?: readThrough ?: return
            }
        val readerPage = readerPageFor(anchorPage) ?: return
        val pages = readerPage.chapter.pages ?: return
        if (pages.isEmpty()) return
        val pageHeight = state.getPageHeight(anchorPage).roundToInt()
        if (pageHeight <= 0) return
        val scrollOffsetPx =
            if (anchorPage === topPage) {
                state.scrollY.roundToInt().coerceAtLeast(0)
            } else {
                0
            }
        val progress =
            computeContinuousChapterProgress(
                pageIndex = readerPage.index,
                pageCount = pages.size,
                scrollOffsetInPagePx = scrollOffsetPx,
                itemHeightPx = pageHeight,
                viewportHeightPx = state.height,
            )
        val inPageFraction =
            if (!hasPendingRestore && anchorPage !is ImagePage.Compose && anchorPage.isDecoded) {
                computeContinuousInPageFraction(
                    scrollOffsetInPagePx = scrollOffsetPx,
                    itemHeightPx = pageHeight,
                    viewportHeightPx = state.height,
                    isLastPage = readerPage.index == pages.lastIndex,
                )
            } else {
                null
            }
        scope.launch {
            host.onContinuousProgressChanged(progress)
            if (inPageFraction != null) {
                host.onContinuousScrollPositionChanged(readerPage, inPageFraction)
            }
        }
    }

    override fun animateTurn(
        direction: Int,
        fromSpread: ImagePage,
    ) {
        state.animateSlideIn(direction)
    }
}
