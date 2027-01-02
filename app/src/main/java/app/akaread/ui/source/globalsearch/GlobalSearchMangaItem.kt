package app.akaread.ui.source.globalsearch

import android.view.View
import androidx.recyclerview.widget.RecyclerView
import eu.davidea.flexibleadapter.FlexibleAdapter
import eu.davidea.flexibleadapter.items.AbstractFlexibleItem
import eu.davidea.flexibleadapter.items.IFlexible
import app.akaread.R
import app.akaread.data.database.models.Manga

class GlobalSearchMangaItem(
    val manga: Manga,
    val isDuplicateInLibrary: Boolean = false,
) : AbstractFlexibleItem<RecyclerView.ViewHolder>() {
    override fun getLayoutRes(): Int = R.layout.source_global_search_controller_card_item

    override fun createViewHolder(
        view: View,
        adapter: FlexibleAdapter<IFlexible<RecyclerView.ViewHolder>>,
    ): RecyclerView.ViewHolder = object : RecyclerView.ViewHolder(view) {}

    override fun bindViewHolder(
        adapter: FlexibleAdapter<IFlexible<RecyclerView.ViewHolder>>,
        holder: RecyclerView.ViewHolder,
        position: Int,
        payloads: MutableList<Any?>?,
    ) = Unit

    override fun equals(other: Any?): Boolean {
        if (other is GlobalSearchMangaItem) {
            return manga.id == other.manga.id
        }
        return false
    }

    override fun hashCode(): Int = manga.id?.toInt() ?: 0
}
