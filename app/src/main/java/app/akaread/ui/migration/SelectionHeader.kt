package app.akaread.ui.migration

import android.view.View
import androidx.recyclerview.widget.RecyclerView
import eu.davidea.flexibleadapter.FlexibleAdapter
import eu.davidea.flexibleadapter.items.AbstractHeaderItem
import eu.davidea.flexibleadapter.items.IFlexible
import app.akaread.R
import app.akaread.databinding.SourceHeaderItemBinding
import app.akaread.ui.base.holder.BaseFlexibleViewHolder

class SelectionHeader : AbstractHeaderItem<SelectionHeader.Holder>() {
    override fun getLayoutRes(): Int = R.layout.source_header_item

    override fun createViewHolder(
        view: View,
        adapter: FlexibleAdapter<IFlexible<RecyclerView.ViewHolder>>,
    ): Holder = Holder(view, adapter)

    override fun bindViewHolder(
        adapter: FlexibleAdapter<IFlexible<RecyclerView.ViewHolder>>,
        holder: Holder,
        position: Int,
        payloads: MutableList<Any?>?,
    ) {}

    class Holder(
        view: View,
        adapter: FlexibleAdapter<IFlexible<RecyclerView.ViewHolder>>,
    ) : BaseFlexibleViewHolder(view, adapter) {
        init {
            val binding = SourceHeaderItemBinding.bind(view)
            binding.title.text = view.context.getString(R.string.select_a_source_then_item_to_migrate)
        }
    }

    override fun equals(other: Any?): Boolean = other is SelectionHeader

    override fun hashCode(): Int = 0
}
