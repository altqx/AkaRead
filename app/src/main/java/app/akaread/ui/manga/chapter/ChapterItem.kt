package app.akaread.ui.manga.chapter

import android.view.View
import androidx.recyclerview.widget.RecyclerView
import eu.davidea.flexibleadapter.FlexibleAdapter
import eu.davidea.flexibleadapter.items.AbstractHeaderItem
import eu.davidea.flexibleadapter.items.IFlexible
import eu.davidea.viewholders.FlexibleViewHolder
import app.akaread.R
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.Manga
import app.akaread.ui.manga.MangaDetailsAdapter
import app.akaread.util.view.groupEdges

class ChapterItem(
    chapter: Chapter,
    val manga: Manga,
) : BaseChapterItem<ChapterHolder, AbstractHeaderItem<FlexibleViewHolder>>(chapter) {
    var isLocked = false

    override fun getLayoutRes(): Int = R.layout.chapters_item

    override fun isSelectable(): Boolean = true

    override fun isSwipeable(): Boolean = !isLocked

    override fun createViewHolder(
        view: View,
        adapter: FlexibleAdapter<IFlexible<RecyclerView.ViewHolder>>,
    ): ChapterHolder = ChapterHolder(view, adapter as MangaDetailsAdapter)

    override fun bindViewHolder(
        adapter: FlexibleAdapter<IFlexible<RecyclerView.ViewHolder>>,
        holder: ChapterHolder,
        position: Int,
        payloads: MutableList<Any?>?,
    ) {
        holder.bind(this, manga)
        val (setTop, setBottom) = groupEdges(adapter, position) { it is ChapterItem }
        holder.setCorners(setTop, setBottom)
    }

    override fun unbindViewHolder(
        adapter: FlexibleAdapter<IFlexible<RecyclerView.ViewHolder>>?,
        holder: ChapterHolder?,
        position: Int,
    ) {
        super.unbindViewHolder(adapter, holder, position)
        (adapter as MangaDetailsAdapter).controller.dismissPopup(position)
    }
}
