package app.akaread.ui.reader.viewer.webtoon

import android.content.Context
import android.view.View
import android.view.ViewGroup.LayoutParams
import androidx.recyclerview.widget.RecyclerView

abstract class WebtoonBaseHolder(
    view: View,
    protected val viewer: WebtoonViewer,
) : RecyclerView.ViewHolder(view) {
    val context: Context get() = itemView.context

    open fun recycle() {}

    protected fun View.wrapContent() {
        layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
    }
}
