package app.akaread.ui.migration

import android.view.View
import androidx.recyclerview.widget.RecyclerView
import coil3.dispose
import eu.davidea.flexibleadapter.FlexibleAdapter
import eu.davidea.flexibleadapter.items.IFlexible
import app.akaread.data.image.coil.loadManga
import app.akaread.databinding.MangaListItemBinding
import app.akaread.ui.base.holder.BaseFlexibleViewHolder
import app.akaread.util.view.setCards

class MangaHolder(
    view: View,
    adapter: FlexibleAdapter<IFlexible<RecyclerView.ViewHolder>>,
    showOutline: Boolean,
) : BaseFlexibleViewHolder(view, adapter) {
    private val binding = MangaListItemBinding.bind(view)

    init {
        setCards(showOutline, binding.card, null)
    }

    fun bind(item: MangaItem) {
        binding.title.text = item.manga.title
        binding.subtitle.text = ""

        binding.coverThumbnail.dispose()
        binding.coverThumbnail.loadManga(item.manga)
    }
}
