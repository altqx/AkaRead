package app.akaread.ui.reader.viewer.webtoon

import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.PointF
import android.util.SparseIntArray
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import androidx.core.view.children
import androidx.core.view.doOnNextLayout
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.WebtoonLayoutManager
import app.akaread.data.download.DownloadManager
import app.akaread.di.fromAppGraph
import app.akaread.ui.reader.ReaderActivity
import app.akaread.ui.reader.ReaderHost
import app.akaread.ui.reader.model.ChapterTransition
import app.akaread.ui.reader.model.ReaderPage
import app.akaread.ui.reader.model.ViewerChapters
import app.akaread.ui.reader.viewer.BaseViewer
import app.akaread.ui.reader.viewer.GamepadHoldLoop
import app.akaread.ui.reader.viewer.computeContinuousChapterProgress
import app.akaread.ui.reader.viewer.computeContinuousScrollOffsetPx
import app.akaread.ui.reader.viewer.computeContinuousSeekTarget
import app.akaread.ui.reader.viewer.JOYSTICK_DEADZONE
import app.akaread.ui.reader.viewer.JOYSTICK_PAN_INTERVAL_MS
import app.akaread.ui.reader.viewer.JOYSTICK_PAN_STEP
import app.akaread.ui.reader.viewer.PAN_STEP
import app.akaread.ui.reader.viewer.ReaderPageImageView
import app.akaread.ui.reader.viewer.ViewerEasing
import app.akaread.ui.reader.viewer.ViewerNavigation
import app.akaread.ui.reader.viewer.WHEEL_ZOOM_FACTOR
import app.akaread.ui.reader.viewer.ZOOM_HOLD_INTERVAL_MS
import app.akaread.ui.reader.viewer.gamepadZoomRate
import app.akaread.ui.reader.viewer.isDpadHatMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

/**
 * Implementation of a [BaseViewer] to display pages with a [RecyclerView].
 */
class WebtoonViewer(
    val activity: ReaderActivity,
    val hasMargins: Boolean = false,
) : BaseViewer {
    private val host: ReaderHost
        get() = activity

    val downloadManager: DownloadManager by fromAppGraph { it.downloadManager }

    override val supportsCropBorders: Boolean = true
    override val isContinuous: Boolean = true

    override fun hasVisibleMargins(): Boolean = hasMargins

    private val scope = MainScope()

    /**
     * Recycler view used by this viewer.
     */
    val recycler = WebtoonRecyclerView(activity)

    /**
     * Frame containing the recycler view.
     */
    private val frame = WebtoonFrame(activity)

    /**
     * Layout manager of the recycler view.
     */
    private val layoutManager = WebtoonLayoutManager(activity)

    /**
     * Adapter of the recycler view.
     */
    private val adapter = WebtoonAdapter(this)

    /**
     * Distance to scroll when the user taps on one side of the recycler view.
     */
    private var scrollDistance = activity.resources.displayMetrics.heightPixels * 3 / 4

    /**
     * Currently active item. It can be a chapter page or a chapter transition.
     */
    private var currentPage: Any? = null

    /**
     * Configuration used by this viewer, like allow taps, or crop image borders.
     */
    val config = WebtoonConfig(scope)

    /**
     * Last known left analog stick position, used by [startJoystickPanLoop] to keep panning (X,
     * while zoomed in) and scrolling (Y, always) for as long as it's held away from center.
     */
    private var joystickX = 0f
    private var joystickY = 0f

    /**
     * Job for the loop that keeps panning/scrolling while the joystick is held, see
     * [startJoystickPanLoop].
     */
    private var joystickPanJob: Job? = null

    /**
     * Last known combined zoom rate from the L2/R2 triggers and the right stick's Y axis, in
     * [-1, 1] (negative zooms out, positive zooms in). Applied by [zoomLoop].
     */
    private var zoomRate = 0f

    /**
     * Keeps zooming for as long as [zoomRate] is non-zero, e.g. while a trigger is held.
     */
    private val zoomLoop = GamepadHoldLoop(scope, activity, ZOOM_HOLD_INTERVAL_MS, { zoomRate }, ::zoomBy)

    private val wheelEasing =
        ViewerEasing(
            onScroll = { dy -> recycler.scrollBy(0, dy) },
            onZoom = { factor -> recycler.onScale(factor) },
        )

    private val measuredPageHeights = SparseIntArray()

    private var pendingRestorePage: ReaderPage? = null
    private var pendingRestoreFraction: Float = 0f

    var pageColorFilter: ColorFilter? = null
        private set

    init {
        recycler.setBackgroundColor(Color.BLACK)
        recycler.isVisible = false // Don't let the recycler layout yet
        recycler.layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        recycler.itemAnimator = null
        recycler.layoutManager = layoutManager
        recycler.adapter = adapter
        recycler.addOnScrollListener(
            object : RecyclerView.OnScrollListener() {
                override fun onScrollStateChanged(
                    recyclerView: RecyclerView,
                    newState: Int,
                ) {
                    if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                        clearPendingRestore()
                        activity.pauseAutoScroll()
                    }
                }

                override fun onScrolled(
                    recyclerView: RecyclerView,
                    dx: Int,
                    dy: Int,
                ) {
                    onScrolled()

                    if (dy > config.menuThreshold || dy < -config.menuThreshold) {
                        host.hideMenu()
                    }

                    if (dy < 0) {
                        val firstIndex = layoutManager.findFirstVisibleItemPosition()
                        val firstItem = adapter.items.getOrNull(firstIndex)
                        if (firstItem is ChapterTransition.Prev && firstItem.to != null) {
                            host.requestPreload(firstItem.to)
                        }
                    }

                    val lastIndex = layoutManager.findLastEndVisibleItemPosition()
                    val lastItem = adapter.items.getOrNull(lastIndex)
                    if (lastItem is ChapterTransition.Next && lastItem.to == null) {
                        host.showMenu()
                    }
                }
            },
        )
        recycler.tapListener = f@{ event ->
            val pos = PointF(event.x / recycler.width, event.y / recycler.height)
            val navigator = config.navigator
            when (navigator.getAction(pos)) {
                ViewerNavigation.NavigationRegion.MENU -> host.toggleMenu()
                ViewerNavigation.NavigationRegion.NEXT, ViewerNavigation.NavigationRegion.RIGHT -> moveToNext()
                ViewerNavigation.NavigationRegion.PREV, ViewerNavigation.NavigationRegion.LEFT -> moveToPrevious()
            }
        }
        recycler.longTapListener = f@{ event ->
            if (activity.menuVisible || config.longTapEnabled) {
                val child = recycler.findChildViewUnder(event.x, event.y)
                if (child != null) {
                    val position = recycler.getChildAdapterPosition(child)
                    val item = adapter.items.getOrNull(position)
                    if (item is ReaderPage) {
                        host.onPageLongTap(item)
                        return@f true
                    }
                }
            }
            false
        }

        config.imagePropertyChangedListener = {
            refreshAdapter()
        }

        config.zoomPropertyChangedListener = {
            frame.enableZoomOut = it
        }
        config.doubleTapZoomPropertyChangedListener = {
            frame.doubleTapZoom = it
        }

        config.navigationModeChangedListener = {
            val showOnStart = config.navigationOverlayForNewUser || config.navigationOverlayOnStart
            activity.binding.navigationOverlay.setNavigation(config.navigator, showOnStart)
        }
        config.navigationModeInvertedListener = { activity.binding.navigationOverlay.showNavigationAgain() }

        frame.layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        frame.addView(recycler)
        frame.doubleTapZoom = config.doubleTapZoom
    }

    private fun checkAllowPreload(page: ReaderPage?): Boolean {
        // Page is transition page - preload allowed
        page ?: return true

        // Initial opening - preload allowed
        currentPage ?: return true

        val nextItem = adapter.items.getOrNull(adapter.items.size - 1)
        val nextChapter = (nextItem as? ChapterTransition.Next)?.to ?: (nextItem as? ReaderPage)?.chapter

        // Allow preload for
        // 1. Going between pages of same chapter
        // 2. Next chapter page
        return when (page.chapter) {
            (currentPage as? ReaderPage)?.chapter -> true
            nextChapter -> true
            else -> false
        }
    }

    /**
     * Returns the view this viewer uses.
     */
    override fun getView(): View = frame

    /**
     * Destroys this viewer. Called when leaving the reader or swapping viewers.
     */
    override fun destroy() {
        super.destroy()
        clearPendingRestore()
        scope.cancel()
    }

    /**
     * Called from the RecyclerView listener when a [page] is marked as active. It notifies the
     * activity of the change and requests the preload of the next chapter if this is the last page.
     */
    private fun onPageSelected(
        page: ReaderPage,
        allowPreload: Boolean,
    ) {
        host.onPageSelected(page, false)

        val pages = page.chapter.pages ?: return
        Timber.d("onReaderPageSelected: ${page.number}/${pages.size}")
        // Preload next chapter once we're within the last 5 pages of the current chapter
        val inPreloadRange = pages.size - page.number < 5
        if (inPreloadRange && allowPreload && page.chapter == adapter.currentChapter) {
            Timber.d("Request preload next chapter because we're at page ${page.number} of ${pages.size}")
            val nextItem = adapter.items.getOrNull(adapter.items.size - 1)
            val transitionChapter = (nextItem as? ChapterTransition.Next)?.to ?: (nextItem as?ReaderPage)?.chapter
            if (transitionChapter != null) {
                Timber.d("Requesting to preload chapter ${transitionChapter.chapter.chapter_number}")
                host.requestPreload(transitionChapter)
            }
        }
    }

    /**
     * Called from the RecyclerView listener when a [transition] is marked as active. It requests the
     * preload of the destination chapter of the transition.
     */
    private fun onTransitionSelected(transition: ChapterTransition) {
        Timber.d("onTransitionSelected: $transition")
        val toChapter = transition.to
        if (toChapter != null) {
            Timber.d("Request preload destination chapter because we're on the transition")
            host.requestPreload(toChapter)
        }
    }

    /**
     * Tells this viewer to set the given [chapters] as active.
     */
    override fun setChapters(chapters: ViewerChapters) {
        Timber.d("setChapters")
        measuredPageHeights.clear()
        if (pendingRestorePage != null && pendingRestorePage?.chapter != chapters.currChapter) {
            clearPendingRestore()
        }
        val forceTransition = config.alwaysShowChapterTransition || currentPage is ChapterTransition
        adapter.setChapters(chapters, forceTransition)

        if (recycler.isGone) {
            Timber.d("Recycler first layout")
            val pages = chapters.currChapter.pages
            if (pages.isNullOrEmpty()) return
            val targetPage = pages[chapters.currChapter.requestedPage.coerceIn(0, pages.lastIndex)]
            restorePagePosition(targetPage, chapters.currChapter.requestedPageScrollFraction)
            recycler.isVisible = true
        }
    }

    /**
     * Tells this viewer to move to the given [page].
     */
    override fun moveToPage(
        page: ReaderPage,
        animated: Boolean,
    ) {
        clearPendingRestore()
        scrollToPageInternal(page)
    }

    override fun restorePagePosition(
        page: ReaderPage,
        scrollFraction: Float,
    ) {
        val fraction = if (scrollFraction.isFinite()) scrollFraction.coerceIn(0f, 1f) else 0f
        if (fraction > 0.001f) {
            pendingRestorePage = page
            pendingRestoreFraction = fraction
        } else {
            clearPendingRestore()
        }
        scrollToPageInternal(page)
        if (fraction > 0.001f) {
            applyPendingRestoreIfReady(page)
        }
    }

    internal fun onPageImageDecoded(
        page: ReaderPage?,
        frame: View,
    ) {
        if (page == null || page !== pendingRestorePage || pendingRestoreFraction <= 0.001f) return
        schedulePendingRestore(page, frame)
    }

    override fun currentSubPageScrollPosition(): Pair<Int, Float>? {
        val pendingPage = pendingRestorePage
        if (pendingPage != null && pendingRestoreFraction > 0.001f) {
            if (adapter.currentChapter == null || pendingPage.chapter == adapter.currentChapter) {
                return pendingPage.index to pendingRestoreFraction.coerceIn(0f, 1f)
            }
        }
        val firstVisiblePos = layoutManager.findFirstVisibleItemPosition()
        if (firstVisiblePos == RecyclerView.NO_POSITION) return null
        val page = adapter.items.getOrNull(firstVisiblePos) as? ReaderPage ?: return null
        if (adapter.currentChapter != null && page.chapter != adapter.currentChapter) return null
        val pages = page.chapter.pages ?: return null
        if (pages.isEmpty()) return null
        val child = layoutManager.findViewByPosition(firstVisiblePos) ?: return null
        val itemHeight = child.height.takeIf { it > 0 } ?: measuredPageHeights.get(firstVisiblePos, 0)
        if (itemHeight <= 0) return null
        val scrollOffsetInPage = (-child.top).coerceAtLeast(0)
        val inPageFraction =
            computeInPageFraction(
                scrollOffsetInPagePx = scrollOffsetInPage,
                itemHeightPx = itemHeight,
                viewportHeightPx = recycler.height,
                isLastPage = page.index == pages.lastIndex,
            )
        return page.index to inPageFraction
    }

    private fun scrollToPageInternal(page: ReaderPage) {
        Timber.d("moveToPage")
        val position = adapter.items.indexOf(page)
        if (position != -1) {
            layoutManager.scrollToPositionWithOffset(position, 0)
            if (layoutManager.findLastEndVisibleItemPosition() == -1) {
                onScrolled(position)
            }
        } else {
            Timber.d("Page $page not found in adapter")
        }
    }

    private fun clearPendingRestore() {
        pendingRestorePage = null
        pendingRestoreFraction = 0f
    }

    private fun applyPendingRestoreIfReady(page: ReaderPage) {
        val position = adapter.items.indexOf(page)
        if (position == -1) return
        val holder = recycler.findViewHolderForAdapterPosition(position) as? WebtoonPageHolder ?: return
        if (holder.isImageDecoded) {
            schedulePendingRestore(page, holder.itemView)
        }
    }

    private fun schedulePendingRestore(
        page: ReaderPage,
        frame: View,
    ) {
        val apply = { targetView: View ->
            if (page === pendingRestorePage && pendingRestoreFraction > 0.001f) {
                val position = adapter.items.indexOf(page)
                if (position != -1) {
                    val pages = page.chapter.pages
                    val height =
                        targetView.height.takeIf { it > 0 }
                            ?: layoutManager.findViewByPosition(position)?.height
                            ?: 0
                    if (height > 0) {
                        val offsetPx =
                            computeContinuousScrollOffsetPx(
                                itemHeightPx = height,
                                viewportHeightPx = recycler.height,
                                inPageFraction = pendingRestoreFraction,
                                isLastPage = pages != null && page.index == pages.lastIndex,
                            )
                        clearPendingRestore()
                        layoutManager.scrollToPositionWithOffset(position, -offsetPx)
                    }
                }
            }
        }
        if (!frame.isLayoutRequested && frame.isLaidOut && frame.height > 0) {
            if (recycler.isInLayout) {
                recycler.post { apply(frame) }
            } else {
                apply(frame)
            }
        } else {
            frame.doOnNextLayout { laidOutView ->
                recycler.post { apply(laidOutView) }
            }
        }
    }

    override fun seekToChapterProgress(
        pages: List<ReaderPage>,
        progress: Float,
    ): Boolean {
        clearPendingRestore()
        if (pages.isEmpty()) return false
        val target = computeContinuousSeekTarget(pages.size, progress)
        val page = pages[target.pageIndex]
        val position = adapter.items.indexOf(page)
        if (position == -1) return false
        val viewHeight =
            layoutManager.findViewByPosition(position)?.height?.takeIf { it > 0 }
                ?: measuredPageHeights.get(position, 0).takeIf { it > 0 }
                ?: recycler.height.coerceAtLeast(1)
        val offsetPx =
            computeContinuousScrollOffsetPx(
                itemHeightPx = viewHeight,
                viewportHeightPx = recycler.height,
                inPageFraction = target.inPageFraction,
                isLastPage = target.pageIndex == pages.lastIndex,
            )
        layoutManager.scrollToPositionWithOffset(position, -offsetPx)
        if (currentPage != page) {
            currentPage = page
            onPageSelected(page, allowPreload = true)
        }
        return true
    }

    fun onScrolled(pos: Int? = null) {
        val position = pos ?: layoutManager.findLastEndVisibleItemPosition()
        val item = adapter.items.getOrNull(position)
        val allowPreload = checkAllowPreload(item as? ReaderPage)
        if (item != null && currentPage != item) {
            currentPage = item
            when (item) {
                is ReaderPage -> onPageSelected(item, allowPreload)
                is ChapterTransition -> onTransitionSelected(item)
            }
        }
        reportContinuousProgress()
    }

    private fun reportContinuousProgress() {
        val firstVisiblePos = layoutManager.findFirstVisibleItemPosition()
        if (firstVisiblePos == RecyclerView.NO_POSITION) return
        val lastVisiblePos = layoutManager.findLastVisibleItemPosition().coerceAtLeast(firstVisiblePos)
        for (i in firstVisiblePos..lastVisiblePos) {
            val h = layoutManager.findViewByPosition(i)?.height ?: 0
            if (h > 0) measuredPageHeights.put(i, h)
        }
        val firstVisiblePage = adapter.items.getOrNull(firstVisiblePos) as? ReaderPage
        val activePage =
            firstVisiblePage
                ?: (currentPage as? ReaderPage)
                ?: return
        val pages = activePage.chapter.pages ?: return
        if (pages.isEmpty()) return
        val pagePos = adapter.items.indexOf(activePage)
        val child = if (pagePos >= 0) layoutManager.findViewByPosition(pagePos) else null
        val itemHeight = child?.height?.takeIf { it > 0 } ?: measuredPageHeights.get(pagePos, 0)
        if (itemHeight <= 0) return
        val scrollOffsetInPage = (-(child?.top ?: 0)).coerceAtLeast(0)
        val progress =
            computeContinuousChapterProgress(
                pageIndex = activePage.index,
                pageCount = pages.size,
                scrollOffsetInPagePx = scrollOffsetInPage,
                itemHeightPx = itemHeight,
                viewportHeightPx = recycler.height,
            )
        host.onContinuousProgressChanged(progress)
        if (pendingRestorePage == null &&
            firstVisiblePage != null &&
            (adapter.currentChapter == null || activePage.chapter == adapter.currentChapter)
        ) {
            val inPageFraction =
                computeInPageFraction(
                    scrollOffsetInPagePx = scrollOffsetInPage,
                    itemHeightPx = itemHeight,
                    viewportHeightPx = recycler.height,
                    isLastPage = activePage.index == pages.lastIndex,
                )
            host.onContinuousScrollPositionChanged(activePage, inPageFraction)
        }
    }

    private fun computeInPageFraction(
        scrollOffsetInPagePx: Int,
        itemHeightPx: Int,
        viewportHeightPx: Int,
        isLastPage: Boolean,
    ): Float {
        if (itemHeightPx <= 0 || scrollOffsetInPagePx <= 0) return 0f
        if (isLastPage) {
            val maxOffset = itemHeightPx - viewportHeightPx
            if (maxOffset <= 0) return 0f
            return (scrollOffsetInPagePx.toFloat() / maxOffset.toFloat()).coerceIn(0f, 1f)
        }
        return (scrollOffsetInPagePx.toFloat() / itemHeightPx.toFloat()).coerceIn(0f, 1f)
    }

    /**
     * Scrolls up by [scrollDistance].
     */
    override fun moveToPrevious() {
        clearPendingRestore()
        if (config.usePageTransitions) {
            recycler.smoothScrollBy(0, -scrollDistance)
        } else {
            recycler.scrollBy(0, -scrollDistance)
        }
    }

    /**
     * Scrolls down by [scrollDistance].
     */
    override fun moveToNext() {
        clearPendingRestore()
        if (config.usePageTransitions) {
            recycler.smoothScrollBy(0, scrollDistance)
        } else {
            recycler.scrollBy(0, scrollDistance)
        }
    }

    override fun isZoomedIn(): Boolean = recycler.isZoomedIn()

    override fun isAtEndOfReader(): Boolean = (currentPage as? ChapterTransition.Next)?.let { it.to == null } ?: false

    override val supportsContinuousAutoScroll: Boolean = true

    override fun scrollByPixels(dy: Int) {
        if (dy != 0) {
            clearPendingRestore()
            recycler.scrollBy(0, dy)
        }
    }

    override fun autoScrollViewportHeight(): Int = recycler.height

    override fun canAutoScrollForward(): Boolean {
        if (isAtEndOfReader()) return false
        if (recycler.height == 0) return true
        if (recycler.canScrollVertically(1)) return true
        val lastItem = adapter.items.lastOrNull()
        return lastItem is ChapterTransition.Next && lastItem.to != null
    }

    /**
     * Zooms the recycler in by one step, e.g. from a gamepad or keyboard press.
     */
    override fun zoomIn() {
        recycler.onScale(ZOOM_STEP)
    }

    /**
     * Zooms the recycler out by one step, e.g. from a gamepad or keyboard press.
     */
    override fun zoomOut() {
        recycler.onScale(1f / ZOOM_STEP)
    }

    /**
     * Pans the zoomed recycler content by [dxRatio]/[dyRatio] of its width/height - the same
     * translation a touch drag applies while zoomed in.
     */
    override fun pan(
        dxRatio: Float,
        dyRatio: Float,
    ) {
        if (!recycler.isZoomedIn()) return
        recycler.zoomScrollBy((recycler.width * dxRatio).roundToInt(), (recycler.height * dyRatio).roundToInt())
    }

    /**
     * Applies one non-animated zoom step scaled by [rate] to the whole recycler, the same way a
     * pinch gesture does.
     */
    override fun zoomBy(rate: Float) {
        if (rate == 0f) return
        val factor = 1f + (ZOOM_HOLD_FACTOR - 1f) * rate.coerceIn(-1f, 1f)
        recycler.onScale(factor)
    }

    override fun setPageColorFilter(filter: ColorFilter?) {
        pageColorFilter = filter
        recycler.children
            .filterIsInstance(ReaderPageImageView::class.java)
            .forEach { it.pageColorFilter = filter }
    }

    /**
     * Called from the containing activity when a key [event] is received. It should return true
     * if the event was handled, false otherwise.
     */
    override fun handleKeyEvent(event: KeyEvent): Boolean {
        // Unlike the pager, the strip scrolls freely, so scrolling and pan/zoom keep going on every
        // auto-repeated ACTION_DOWN a held key generates. One move per press for the rest: the
        // bumpers and left/right while not zoomed, plus the volume keys, whose repeat is OEM-dependent.
        val isDown = event.action == KeyEvent.ACTION_DOWN
        val isInitialDown = isDown && event.repeatCount == 0

        when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_DOWN -> {
                if (!config.volumeKeysEnabled || activity.menuVisible) {
                    return false
                } else if (isInitialDown) {
                    if (!config.volumeKeysInverted) moveToNext() else moveToPrevious()
                }
            }
            KeyEvent.KEYCODE_VOLUME_UP -> {
                if (!config.volumeKeysEnabled || activity.menuVisible) {
                    return false
                } else if (isInitialDown) {
                    if (!config.volumeKeysInverted) moveToPrevious() else moveToNext()
                }
            }
            // While the menu is open, let the dpad/arrow keys drive normal Android focus
            // navigation between the menu's buttons instead of scrolling/panning pages. Up/down
            // always scroll - the reading motion is vertical, so it should never get hijacked
            // into panning. Left/right pan while zoomed in (matching the bumpers' direction
            // below), otherwise scroll a step at a time like the bumpers do.
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (activity.menuVisible) return false
                if (isZoomedIn()) {
                    if (isDown) pan(-PAN_STEP, 0f)
                } else if (isInitialDown) {
                    moveToNext()
                }
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (activity.menuVisible) return false
                if (isZoomedIn()) {
                    if (isDown) pan(PAN_STEP, 0f)
                } else if (isInitialDown) {
                    moveToPrevious()
                }
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                if (activity.menuVisible) return false
                if (isDown) moveToPrevious()
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (activity.menuVisible) return false
                if (isDown) moveToNext()
            }
            KeyEvent.KEYCODE_PAGE_UP -> if (isDown) moveToPrevious()
            KeyEvent.KEYCODE_PAGE_DOWN -> if (isDown) moveToNext()
            KeyEvent.KEYCODE_SPACE -> {
                if (activity.menuVisible) return false
                if (isDown) {
                    if (event.isShiftPressed) moveToPrevious() else moveToNext()
                }
            }

            // Gamepad shoulder buttons scroll up/down.
            KeyEvent.KEYCODE_BUTTON_L1 -> if (isInitialDown) moveToPrevious()
            KeyEvent.KEYCODE_BUTTON_R1 -> if (isInitialDown) moveToNext()

            // Gamepad X/Y zoom the recycler in/out, repeating while held.
            KeyEvent.KEYCODE_BUTTON_Y -> if (isDown) zoomIn()
            KeyEvent.KEYCODE_BUTTON_X -> if (isDown) zoomOut()
            else -> return false
        }
        return true
    }

    /**
     * Called from the containing activity when a generic motion [event] is received. It should
     * return true if the event was handled, false otherwise.
     */
    override fun handleGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.isFromSource(InputDevice.SOURCE_CLASS_POINTER) && event.action == MotionEvent.ACTION_SCROLL) {
            val vScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
            if (vScroll == 0.0f) return false
            if (event.metaState and KeyEvent.META_CTRL_ON != 0) {
                wheelEasing.zoomBy(WHEEL_ZOOM_FACTOR.pow(vScroll), scope)
            } else {
                clearPendingRestore()
                val scrollFactor = ViewConfiguration.get(activity).scaledVerticalScrollFactor
                wheelEasing.scrollBy(-vScroll * scrollFactor, scope)
            }
            return true
        }
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.action != MotionEvent.ACTION_MOVE) {
            return false
        }

        if (event.isDpadHatMotion()) return false

        // The horizontal axis pans while zoomed in; the vertical axis always scrolls the strip
        // instead, regardless of zoom (see the d-pad up/down comment above). The loop itself
        // runs whenever either axis is deflected - it's only the pan action that's zoom-gated.
        joystickX = event.getAxisValue(MotionEvent.AXIS_X)
        joystickY = event.getAxisValue(MotionEvent.AXIS_Y)
        val deflected = abs(joystickX) > JOYSTICK_DEADZONE || abs(joystickY) > JOYSTICK_DEADZONE
        if (deflected && !activity.menuVisible) {
            startJoystickPanLoop()
        } else {
            joystickPanJob?.cancel()
        }

        zoomRate = event.gamepadZoomRate()
        zoomLoop.update()

        return deflected || zoomRate != 0f
    }

    /**
     * The joystick only sends a [MotionEvent] when its axes change, but panning/scrolling should
     * continue for as long as it's held away from center. This starts a loop, independent of
     * zoom level, that keeps applying the last known [joystickX]/[joystickY] values until both
     * axes are released/re-centered or the menu opens - panning horizontally while zoomed in,
     * and always scrolling vertically.
     */
    private fun startJoystickPanLoop() {
        if (joystickPanJob?.isActive == true) return
        joystickPanJob =
            scope.launch {
                while (isActive) {
                    val x = joystickX
                    val y = joystickY
                    if (activity.menuVisible || (abs(x) <= JOYSTICK_DEADZONE && abs(y) <= JOYSTICK_DEADZONE)) {
                        break
                    }
                    if (isZoomedIn() && abs(x) > JOYSTICK_DEADZONE) {
                        pan(x * -JOYSTICK_PAN_STEP, 0f)
                    }
                    if (abs(y) > JOYSTICK_DEADZONE) {
                        recycler.scrollBy(0, (recycler.height * y * JOYSTICK_SCROLL_STEP).roundToInt())
                    }
                    delay(JOYSTICK_PAN_INTERVAL_MS.milliseconds)
                }
            }
    }

    /**
     * Notifies adapter of changes around the current page to trigger a relayout in the recycler.
     * Used when an image configuration is changed.
     */
    private fun refreshAdapter() {
        val position = layoutManager.findLastEndVisibleItemPosition()
        val start = max(0, position - 3)
        val end = min(adapter.itemCount, position + 4)
        val count = end - start
        if (count > 0) {
            recycler.post {
                val safeCount = min(count, adapter.itemCount - start)
                if (start < adapter.itemCount && safeCount > 0) {
                    adapter.notifyItemRangeChanged(start, safeCount)
                }
            }
        }
    }
}

/** Fraction of the recycler's height scrolled per joystick tick at full deflection. */
private const val JOYSTICK_SCROLL_STEP = 0.03f

/** Per-tick scale multiplier at full rate for [WebtoonViewer.zoomBy]'s held zoom. */
private const val ZOOM_HOLD_FACTOR = 1.035f

/** Scale multiplier applied per gamepad/keyboard press for [WebtoonViewer.zoomIn]/[WebtoonViewer.zoomOut]. */
private const val ZOOM_STEP = 1.25f
