package app.akaread.widget

import android.content.Context
import android.util.AttributeSet
import androidx.core.view.WindowInsetsCompat.Type.systemBars
import androidx.viewpager.widget.ViewPager
import app.akaread.util.system.rootWindowInsetsCompat
import kotlin.math.max

class MeasuredViewPager
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
    ) : ViewPager(context, attrs) {
        var maxHeight = 0
            set(value) {
                field = value
                requestLayout()
            }

        override fun onMeasure(
            widthMeasureSpec: Int,
            heightMeasureSpec: Int,
        ) {
            var heightSpec = heightMeasureSpec
            super.onMeasure(widthMeasureSpec, heightSpec)
            var height = 0
            val childWidthSpec =
                MeasureSpec.makeMeasureSpec(
                    max(0, MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight),
                    MeasureSpec.getMode(widthMeasureSpec),
                )
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                child.measure(childWidthSpec, MeasureSpec.UNSPECIFIED)
                val h = child.measuredHeight
                if (h > height) height = h
            }
            if (height != 0) {
                heightSpec = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
            }
            if (maxHeight < height + (rootWindowInsetsCompat?.getInsets(systemBars())?.bottom ?: 0)) {
                heightSpec = MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST)
            }
            super.onMeasure(widthMeasureSpec, heightSpec)
        }
    }
