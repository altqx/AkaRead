package app.akaread.widget

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.FrameLayout
import androidx.core.view.updateLayoutParams
import app.akaread.R
import app.akaread.databinding.SortTextViewBinding
import app.akaread.util.view.setVectorCompat

class SortTextView constructor(
    context: Context,
    attrs: AttributeSet?,
) : FrameLayout(context, attrs) {
    var text: CharSequence
        get() {
            return binding.textView.text
        }
        set(value) {
            binding.textView.text = value
        }

    var state: State = State.NONE
        set(value) {
            field = value
            updateDrawable()
        }

    private val binding =
        SortTextViewBinding.inflate(
            LayoutInflater.from(context),
            this,
            false,
        )
    private var mOnSortChangeListener: OnSortChangeListener? = null

    init {
        addView(binding.root)
        val a = context.obtainStyledAttributes(attrs, R.styleable.SortTextView, 0, 0)

        val str = a.getString(R.styleable.SortTextView_android_text) ?: ""
        text = str

        val maxLines = a.getInt(R.styleable.SortTextView_android_maxLines, Int.MAX_VALUE)
        binding.textView.maxLines = maxLines

        val resourceId = a.getResourceId(R.styleable.SortTextView_android_textAppearance, 0)
        if (resourceId != 0) {
            binding.textView.setTextAppearance(resourceId)
        }

        val drawablePadding = a.getDimensionPixelSize(R.styleable.SortTextView_android_drawablePadding, 0)
        if (drawablePadding != 0) {
            binding.textView.updateLayoutParams<MarginLayoutParams> {
                marginStart = drawablePadding
            }
        }

        a.recycle()

        setOnClickListener {
            state =
                when (state) {
                    State.DESCENDING -> State.ASCENDING
                    else -> State.DESCENDING
                }
            mOnSortChangeListener?.onSortChanged(this, state)
        }
    }

    fun setOnSortChangeListener(listener: OnSortChangeListener?) {
        mOnSortChangeListener = listener
    }

    fun updateDrawable() {
        with(binding.sortImageView) {
            when (state) {
                State.ASCENDING -> {
                    setVectorCompat(R.drawable.ic_arrow_upward_24dp, R.attr.colorPrimary)
                }
                State.DESCENDING -> {
                    setVectorCompat(R.drawable.ic_arrow_downward_24dp, R.attr.colorPrimary)
                }
                State.NONE -> {
                    setVectorCompat(R.drawable.ic_blank_24dp, R.attr.colorOnSurface)
                }
            }
        }
    }

    enum class State {
        ASCENDING,
        DESCENDING,
        NONE,
    }

    fun interface OnSortChangeListener {
        fun onSortChanged(
            buttonView: SortTextView,
            state: State,
        )
    }
}
