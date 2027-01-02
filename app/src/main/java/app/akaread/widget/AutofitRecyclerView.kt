package app.akaread.widget

import android.content.Context
import android.util.AttributeSet
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import app.akaread.util.system.dpToPx
import app.akaread.util.system.pxToDp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

class AutofitRecyclerView
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
    ) : androidx.recyclerview.widget.RecyclerView(context, attrs) {
        var manager: LayoutManager = GridLayoutManagerAccurateOffset(context, 1)

        var lastMeasuredWidth = 0
        var columnWidth = -1f
            set(value) {
                field = value
                if (width > 0) {
                    setSpan(true)
                }
            }

        var spanCount = 0
            set(value) {
                field = value
                if (value > 0) {
                    managerSpanCount = value
                }
            }

        val itemWidth: Int
            get() {
                return if (width == 0) {
                    measuredWidth / getTempSpan()
                } else {
                    width / managerSpanCount
                }
            }

        init {
            layoutManager = manager
        }

        var managerSpanCount: Int
            get() {
                return (manager as? GridLayoutManager)?.spanCount ?: (manager as StaggeredGridLayoutManager).spanCount
            }
            set(value) {
                (manager as? GridLayoutManager)?.spanCount = value
                (manager as? StaggeredGridLayoutManager)?.spanCount = value
            }

        private fun getTempSpan(): Int {
            if (columnWidth > 0) {
                val dpWidth = (measuredWidth.toFloat().pxToDp / 100f).roundToInt()
                return max(1, (dpWidth / columnWidth).roundToInt())
            }
            return 3
        }

        override fun onMeasure(
            widthSpec: Int,
            heightSpec: Int,
        ) {
            super.onMeasure(widthSpec, heightSpec)
            setSpan()
            if (width == 0) {
                spanCount = getTempSpan()
            }
        }

        override fun onLayout(
            changed: Boolean,
            l: Int,
            t: Int,
            r: Int,
            b: Int,
        ) {
            super.onLayout(changed, l, t, r, b)
            setSpan()
            lastMeasuredWidth = width
        }

        private fun setSpan(force: Boolean = false) {
            if ((
                    spanCount == 0 ||
                        force ||
                        (width != lastMeasuredWidth && abs(width - lastMeasuredWidth) > 100.dpToPx)
                ) &&
                columnWidth > 0
            ) {
                val dpWidth = (width.pxToDp / 100f).roundToInt()
                val count = max(1, (dpWidth / columnWidth).roundToInt())
                // The staggered manager throws when set mid-layout or scroll, even to the same count
                if (count != spanCount) {
                    spanCount = count
                }
            }
        }

        companion object {
            private const val MULTIPLE_PERCENT = 0.25f
            const val MULTIPLE = MULTIPLE_PERCENT * 100
        }
    }
