package app.akaread.ui.migration

import android.view.View
import androidx.recyclerview.widget.RecyclerView
import eu.davidea.flexibleadapter.FlexibleAdapter
import eu.davidea.flexibleadapter.items.AbstractSectionableItem
import eu.davidea.flexibleadapter.items.IFlexible
import app.akaread.R
import eu.kanade.tachiyomi.source.Source

data class SourceItem(
    val source: Source,
    val header: SelectionHeader? = null,
    val numberOfItems: Int,
    val isUninstalled: Boolean,
    val isObsolete: Boolean,
) : AbstractSectionableItem<SourceHolder, SelectionHeader>(header) {
    override fun getLayoutRes(): Int = R.layout.migration_card_item

    override fun createViewHolder(
        view: View,
        adapter: FlexibleAdapter<IFlexible<RecyclerView.ViewHolder>>,
    ): SourceHolder = SourceHolder(view, adapter as SourceAdapter)

    override fun bindViewHolder(
        adapter: FlexibleAdapter<IFlexible<RecyclerView.ViewHolder>>,
        holder: SourceHolder,
        position: Int,
        payloads: MutableList<Any?>?,
    ) {
        holder.bind(this)
    }
}
