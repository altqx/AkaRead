package app.akaread.ui.migration

import eu.davidea.flexibleadapter.FlexibleAdapter
import eu.davidea.flexibleadapter.items.IFlexible

class SourceAdapter(
    val allClickListener: OnAllClickListener,
) : FlexibleAdapter<IFlexible<*>>(null, allClickListener, true) {
    init {
        setDisplayHeadersAtStartUp(true)
    }

    interface OnAllClickListener {
        fun onAllClick(position: Int)
    }
}
