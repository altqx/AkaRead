package app.akaread.ui.library.filter

import android.view.View
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import eu.davidea.flexibleadapter.FlexibleAdapter
import eu.davidea.flexibleadapter.items.AbstractFlexibleItem
import eu.davidea.flexibleadapter.items.IFlexible
import app.akaread.R
import app.akaread.databinding.CategoriesItemBinding
import app.akaread.ui.base.holder.BaseFlexibleViewHolder

class ManageFilterItem(
    val char: Char,
) : AbstractFlexibleItem<ManageFilterItem.Holder>() {
    override fun getLayoutRes(): Int = R.layout.categories_item

    override fun createViewHolder(
        view: View,
        adapter: FlexibleAdapter<IFlexible<RecyclerView.ViewHolder>>,
    ): Holder = Holder(view, adapter)

    override fun bindViewHolder(
        adapter: FlexibleAdapter<IFlexible<RecyclerView.ViewHolder>>,
        holder: Holder,
        position: Int,
        payloads: MutableList<Any>,
    ) {
        holder.bind(char)
    }

    override fun isDraggable(): Boolean = true

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other is ManageFilterItem) {
            return char == other.char
        }
        return false
    }

    override fun hashCode(): Int = char.hashCode()

    class Holder(
        val view: View,
        adapter: FlexibleAdapter<IFlexible<RecyclerView.ViewHolder>>,
    ) : BaseFlexibleViewHolder(view, adapter, true) {
        private val binding = CategoriesItemBinding.bind(view)

        init {
            binding.image.isVisible = false
            binding.editButton.isVisible = false
            binding.editText.isVisible = false
            setDragHandleView(binding.reorder)
        }

        fun bind(char: Char) {
            binding.title.setText(FilterBottomSheet.Filters.filterOf(char)?.stringRes ?: 0)
        }
    }
}
