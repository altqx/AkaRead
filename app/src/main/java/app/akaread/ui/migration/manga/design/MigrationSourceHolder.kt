package app.akaread.ui.migration.manga.design

import android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
import android.view.View
import app.akaread.databinding.MigrationSourceItemBinding
import app.akaread.source.icon
import app.akaread.source.nameBasedOnEnabledLanguages
import eu.kanade.tachiyomi.source.online.HttpSource
import app.akaread.ui.base.holder.BaseFlexibleViewHolder

class MigrationSourceHolder(
    view: View,
    val adapter: MigrationSourceAdapter,
) : BaseFlexibleViewHolder(view, adapter) {
    private val binding = MigrationSourceItemBinding.bind(view)

    init {
        setDragHandleView(binding.reorder)
    }

    fun bind(
        source: HttpSource,
        sourceEnabled: Boolean,
    ) {
        binding.title.text = source.nameBasedOnEnabledLanguages(adapter.enabledLanguages, adapter.extensionManager)
        // Update circle letter image.
        itemView.post {
            val icon = source.icon()
            if (icon != null) binding.sourceImage.setImageDrawable(icon)
        }

        if (sourceEnabled) {
            binding.title.alpha = 1.0f
            binding.sourceImage.alpha = 1.0f
            binding.title.paintFlags = binding.title.paintFlags and STRIKE_THRU_TEXT_FLAG.inv()
        } else {
            binding.title.alpha = DISABLED_ALPHA
            binding.sourceImage.alpha = DISABLED_ALPHA
            binding.title.paintFlags = binding.title.paintFlags or STRIKE_THRU_TEXT_FLAG
        }
    }

    /**
     * Called when an item is released.
     *
     * @param position The position of the released item.
     */
    override fun onItemReleased(position: Int) {
        super.onItemReleased(position)
        adapter.updateItems()
    }

    companion object {
        private const val DISABLED_ALPHA = 0.3f
    }
}
