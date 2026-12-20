package app.akaread.ui.base

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import androidx.core.view.marginTop
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import eu.davidea.fastscroller.FastScroller
import app.akaread.R
import app.akaread.ui.base.controller.BaseController
import app.akaread.util.system.dpToPx
import app.akaread.util.system.dpToPxEnd
import app.akaread.util.system.isLTR
import kotlin.math.abs

@Suppress("LeakingThis")
open class MaterialFastScroll
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
    ) : FastScroller(context, attrs) {
        var canScroll = false
        var startY = -1f
        var scrollOffset = 0
        var controller: BaseController<*>? = null

        init {
            setViewsToUse(
                R.layout.material_fastscroll,
                R.id.fast_scroller_bubble,
                R.id.fast_scroller_handle,
            )
            autoHideEnabled = true
            ignoreTouchesOutsideHandle = false
            updateScrollListener()
        }

        val isFastScrolling: Boolean
            get() = handle.isSelected

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val rv = recyclerView ?: return false
            if (controller?.isDragging == true ||
                rv.computeVerticalScrollRange() <= rv.computeVerticalScrollExtent()
            ) {
                return if (startY > -1f || controller?.isDragging == true) {
                    dispatchTouchToRecycler(event)
                    false
                } else {
                    super.onTouchEvent(event)
                }
            }

            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    val isHandleVisible = handle.visibility == VISIBLE && handle.alpha > 0.05f
                    if (!isHandleVisible) return false
                    if (
                        if (context.resources.isLTR) {
                            event.x < handle.x - handle.paddingStart
                        } else {
                            event.x > handle.width + handle.paddingStart
                        }
                    ) {
                        return false
                    }
                    val hitPad = 16.dpToPx
                    if (event.y < handle.y - hitPad || event.y > handle.y + handle.height + hitPad) {
                        return false
                    }
                    startY = event.y
                    dispatchTouchToRecycler(event)
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val y = event.y
                    if (!canScroll && abs(y - startY) > 15.dpToPx) {
                        canScroll = true
                        handle.isSelected = true
                        notifyScrollStateChange(true)
                        showBubble()
                        showScrollbar()
                        dispatchTouchToRecycler(event) { action = MotionEvent.ACTION_CANCEL }
                    }
                    if (canScroll) {
                        setBubbleAndHandlePosition(y)
                        setRecyclerViewPosition(y)
                    } else {
                        dispatchTouchToRecycler(event)
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    startY = -1f
                    if (!canScroll) {
                        dispatchTouchToRecycler(event)
                        return true
                    }
                    canScroll = false
                }
            }
            return super.onTouchEvent(event)
        }

        private fun dispatchTouchToRecycler(
            event: MotionEvent,
            block: (MotionEvent.() -> Unit)? = null,
        ) {
            val rv = recyclerView ?: return
            val ev2 = MotionEvent.obtain(event)
            ev2.offsetLocation(this.x, this.y)
            block?.invoke(ev2)
            rv.dispatchTouchEvent(ev2)
            ev2.recycle()
        }

        override fun setBubbleAndHandlePosition(y: Float) {
            super.setBubbleAndHandlePosition(y)
            if (bubbleEnabled) {
                bubble.y = handle.y - bubble.height / 2f + handle.height / 2f
                bubble.translationX = (-45f).dpToPxEnd(resources)
            }
        }

        override fun setRecyclerViewPosition(y: Float) {
            if (recyclerView != null) {
                val targetPos = getTargetPos(y)
                when (val lm = layoutManager) {
                    is StaggeredGridLayoutManager -> lm.scrollToPositionWithOffset(targetPos, scrollOffset)
                    is LinearLayoutManager -> lm.scrollToPositionWithOffset(targetPos, scrollOffset)
                }
                updateBubbleText(targetPos)
            }
        }

        private fun updateScrollListener() {
            onScrollListener =
                object : RecyclerView.OnScrollListener() {
                    override fun onScrolled(
                        recyclerView: RecyclerView,
                        dx: Int,
                        dy: Int,
                    ) {
                        if (!isEnabled || bubble == null || handle.isSelected) return
                        val verticalScrollOffset = recyclerView.computeVerticalScrollOffset()
                        val verticalScrollRange = recyclerView.computeVerticalScrollRange() - marginTop
                        val scrollableRange = (verticalScrollRange - height).toFloat()
                        if (scrollableRange <= 0f) return
                        val proportion = (verticalScrollOffset.toFloat() / scrollableRange).coerceIn(0f, 1f)
                        setBubbleAndHandlePosition(height * proportion)
                        if (minimumScrollThreshold == 0 || dy == 0 || abs(dy) > minimumScrollThreshold || scrollbarAnimator.isAnimating) {
                            showScrollbar()
                            if (autoHideEnabled) hideScrollbar()
                        }
                    }
                }
        }
    }
