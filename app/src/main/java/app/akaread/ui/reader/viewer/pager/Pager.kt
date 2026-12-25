package app.akaread.ui.reader.viewer.pager

import android.content.Context
import android.graphics.Canvas
import android.os.Parcelable
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.animation.Interpolator
import android.view.animation.PathInterpolator
import android.widget.Scroller
import androidx.viewpager.widget.DirectionalViewPager
import androidx.viewpager.widget.ViewPager
import app.akaread.ui.reader.viewer.BookCurlGeometry
import app.akaread.ui.reader.viewer.BookCurlRenderConfig
import app.akaread.ui.reader.viewer.BookCurlRenderer
import app.akaread.ui.reader.viewer.GestureDetectorWithLongTap
import app.akaread.util.system.animatorDurationScale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pager implementation that listens for tap and long tap and allows temporarily disabling touch
 * events in order to work with child views that need to disable touch events on this parent. The
 * pager can also be declared to be vertical by creating it with [isHorizontal] to false.
 */
open class Pager(
    context: Context,
    private val isHorizontal: Boolean = true,
) : DirectionalViewPager(context, isHorizontal) {
    /**
     * Tap listener function to execute when a tap is detected.
     */
    var tapListener: ((MotionEvent) -> Unit)? = null

    /**
     * Long tap listener function to execute when a long tap is detected.
     */
    var longTapListener: ((MotionEvent) -> Boolean)? = null

    var isRestoring = false

    private val curlRenderer = BookCurlRenderer()
    private var curlConfig = BookCurlRenderConfig()
    private var curlScrollState: Int = ViewPager.SCROLL_STATE_IDLE
    private var curlPosition: Int = 0
    private var curlOffset: Float = 0f
    private var touchDownY: Float = 0f
    private var activeDragTiltRadians: Float = 0f
    private var defaultScroller: Scroller? = null
    private var curlScrollerInstalled: Boolean = false

    private val curlPageChangeListener =
        object : ViewPager.OnPageChangeListener {
            override fun onPageScrolled(
                position: Int,
                positionOffset: Float,
                positionOffsetPixels: Int,
            ) {
                curlPosition = position
                curlOffset = positionOffset
                if (curlConfig.enabled && isHorizontal && BookCurlGeometry.isCurlActive(positionOffset)) {
                    invalidate()
                }
            }

            override fun onPageSelected(position: Int) = Unit

            override fun onPageScrollStateChanged(state: Int) {
                curlScrollState = state
                if (state == ViewPager.SCROLL_STATE_IDLE) {
                    activeDragTiltRadians = 0f
                    curlOffset = 0f
                    curlRenderer.release()
                } else if (state == ViewPager.SCROLL_STATE_DRAGGING) {
                    curlRenderer.invalidateSnapshots()
                }
            }
        }

    init {
        addOnPageChangeListener(curlPageChangeListener)
    }

    fun updateBookCurlConfig(config: BookCurlRenderConfig) {
        val wasEnabled = curlConfig.enabled
        curlConfig = config
        if (!config.enabled || !isHorizontal) {
            activeDragTiltRadians = 0f
            curlRenderer.release()
            if (curlScrollerInstalled) {
                restoreDefaultScroller()
            }
        } else {
            curlRenderer.invalidateSnapshots()
            if (!curlScrollerInstalled) {
                installBookCurlScroller()
            }
        }
        if (wasEnabled != config.enabled) {
            invalidate()
        }
    }

    fun invalidateBookCurlSnapshots() {
        curlRenderer.invalidateSnapshots()
    }

    override fun onDetachedFromWindow() {
        curlRenderer.release()
        super.onDetachedFromWindow()
    }

    override fun dispatchDraw(canvas: Canvas) {
        val activeCurl =
            isHorizontal &&
                curlConfig.enabled &&
                BookCurlGeometry.isCurlActive(curlOffset)
        if (activeCurl) {
            val clientW = (width - paddingLeft - paddingRight).coerceAtLeast(1)
            val leadingPageLeft = BookCurlGeometry.leadingPageLeft(scrollX, curlOffset, clientW) + paddingLeft
            val leftView = findChildNearLeft(leadingPageLeft, clientW)
            val rightView = findChildNearLeft(leadingPageLeft + clientW, clientW)
            if (leftView != null && rightView != null) {
                val effectiveTilt =
                    if (curlScrollState == ViewPager.SCROLL_STATE_DRAGGING) {
                        activeDragTiltRadians
                    } else {
                        activeDragTiltRadians * 0.45f
                    }
                val drawn =
                    curlRenderer.drawCurl(
                        canvas = canvas,
                        scrollX = scrollX,
                        scrollY = scrollY,
                        viewportWidth = width,
                        viewportHeight = height,
                        leftView = leftView,
                        rightView = rightView,
                        leftKey = System.identityHashCode(leftView) xor (curlPosition * 31),
                        rightKey = System.identityHashCode(rightView) xor ((curlPosition + 1) * 31),
                        positionOffset = curlOffset,
                        tiltRadians = effectiveTilt,
                        config = curlConfig,
                    )
                if (drawn) return
            }
        }
        super.dispatchDraw(canvas)
    }

    private fun findChildNearLeft(
        expectedLeft: Int,
        clientWidth: Int,
    ): View? {
        var best: View? = null
        var bestDist = Int.MAX_VALUE
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val dist = abs(child.left - expectedLeft)
            if (dist < bestDist && dist <= clientWidth / 3) {
                bestDist = dist
                best = child
            }
        }
        return best
    }

    private fun installBookCurlScroller() {
        runCatching {
            val field = DirectionalViewPager::class.java.getDeclaredField("mScroller")
            field.isAccessible = true
            if (defaultScroller == null) {
                defaultScroller = field.get(this) as? Scroller
            }
            field.set(this, BookCurlScroller(context, CURL_INTERPOLATOR))
            curlScrollerInstalled = true
        }
    }

    private fun restoreDefaultScroller() {
        runCatching {
            val original = defaultScroller ?: return
            val field = DirectionalViewPager::class.java.getDeclaredField("mScroller")
            field.isAccessible = true
            field.set(this, original)
            curlScrollerInstalled = false
        }
    }

    override fun onRestoreInstanceState(state: Parcelable?) {
        isRestoring = true
        val currentItem = currentItem
        super.onRestoreInstanceState(state)
        setCurrentItem(currentItem, false)
        isRestoring = false
    }

    /**
     * Gesture listener that implements tap and long tap events.
     */
    private val gestureListener =
        object : GestureDetectorWithLongTap.Listener() {
            override fun onSingleTapConfirmed(ev: MotionEvent): Boolean {
                tapListener?.invoke(ev)
                return true
            }

            override fun onLongTapConfirmed(ev: MotionEvent) {
                val listener = longTapListener
                if (listener != null && listener.invoke(ev)) {
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                }
            }
        }

    /**
     * Gesture detector which handles motion events.
     */
    private val gestureDetector = GestureDetectorWithLongTap(context, gestureListener)

    /**
     * Whether the gesture detector is currently enabled.
     */
    private var isGestureDetectorEnabled = true

    /**
     * Dispatches a touch event.
     */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (isHorizontal && curlConfig.enabled) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touchDownY = ev.y
                    activeDragTiltRadians = 0f
                }
                MotionEvent.ACTION_MOVE -> {
                    if (ev.pointerCount == 1) {
                        activeDragTiltRadians =
                            BookCurlGeometry.computeTiltRadiansFromDrag(
                                dragDeltaY = ev.y - touchDownY,
                                viewportHeight = height.toFloat(),
                            )
                    }
                }
            }
        }
        val handled = super.dispatchTouchEvent(ev)
        if (isGestureDetectorEnabled) {
            gestureDetector.onTouchEvent(ev)
        }
        return handled
    }

    /**
     * Whether the given [ev] should be intercepted. Only used to prevent crashes when child
     * views manipulate [requestDisallowInterceptTouchEvent].
     */
    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean =
        try {
            super.onInterceptTouchEvent(ev)
        } catch (e: IllegalArgumentException) {
            false
        }

    /**
     * Handles a touch event. Only used to prevent crashes when child views manipulate
     * [requestDisallowInterceptTouchEvent].
     */
    override fun onTouchEvent(ev: MotionEvent): Boolean =
        try {
            super.onTouchEvent(ev)
        } catch (e: IllegalArgumentException) {
            false
        }

    /**
     * Executes the given key event when this pager has focus. Just do nothing because the reader
     * already dispatches key events to the viewer and has more control than this method.
     */
    override fun executeKeyEvent(event: KeyEvent): Boolean {
        // Disable viewpager's default key event handling
        return false
    }

    /**
     * Enables or disables the gesture detector.
     */
    fun setGestureDetectorEnabled(enabled: Boolean) {
        isGestureDetectorEnabled = enabled
    }

    private class BookCurlScroller(
        private val ctx: Context,
        interpolator: Interpolator,
    ) : Scroller(ctx, interpolator) {
        override fun startScroll(
            startX: Int,
            startY: Int,
            dx: Int,
            dy: Int,
            duration: Int,
        ) {
            val scale = ctx.animatorDurationScale
            val targetDuration =
                if (scale <= 0f) {
                    1
                } else {
                    // DirectionalViewPager passes 200ms for programmatic tap turns; stretch to Apple Books ~380ms sweep.
                    val base = if (duration <= 210) TAP_CURL_DURATION_MS else duration.coerceIn(240, 460)
                    (base * scale).roundToInt().coerceAtLeast(1)
                }
            super.startScroll(startX, startY, dx, dy, targetDuration)
        }
    }

    companion object {
        private const val TAP_CURL_DURATION_MS = 380
        private val CURL_INTERPOLATOR: Interpolator = PathInterpolator(0.22f, 0.08f, 0.25f, 1.0f)
    }
}
