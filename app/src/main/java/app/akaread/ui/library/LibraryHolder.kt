package app.akaread.ui.library

import android.view.View
import android.widget.ImageView
import androidx.core.view.isVisible
import app.akaread.ui.base.holder.BaseFlexibleViewHolder
import app.akaread.util.isLocal

/**
 * Generic class used to hold the displayed data of a manga in the library.
 * @param view the inflated view for this holder.
 * @param adapter the adapter handling this holder.
 * @param listener a listener to react to the single tap and long tap events.
 */

abstract class LibraryHolder(
    view: View,
    val adapter: LibraryCategoryAdapter,
) : BaseFlexibleViewHolder(view, adapter) {
    protected val color = adapter.colors.searchHighlight

    /**
     * Method called from [LibraryCategoryAdapter.onBindViewHolder]. It updates the data for this
     * holder with the given manga.
     *
     * @param item the manga item to bind.
     */
    abstract fun onSetValues(item: LibraryItem)

    /** Shows the manga's source icon in [badge] if source badges are on, see [LibrarySourceIconCache]. */
    fun setSourceBadge(
        badge: ImageView,
        item: LibraryItem,
    ) {
        val sourceId = item.manga.source.takeIf { LibraryItem.showSourceBadge && !item.manga.isBlank() }
        // The cache is a plain map lookup here (loading happens on IO), so this stays cheap
        // even on every bind, and a badge whose icon arrives late shows on the next bind.
        val icon = sourceId?.let { adapter.sourceIcons.get(badge.context, it) }
        badge.setImageDrawable(icon)
        badge.isVisible = icon != null
    }

    fun setUnreadBadge(
        badge: LibraryBadge,
        item: LibraryItem,
    ) {
        val showTotal = item.header.category.sortingMode() == LibrarySort.TotalChapters
        badge.setUnreadDownload(
            when {
                showTotal -> item.manga.totalChapters
                item.unreadType == 2 -> item.manga.unread
                item.unreadType == 1 -> if (item.manga.unread > 0) -1 else -2
                else -> -2
            },
            when {
                item.downloadCount == -1 -> -1
                item.manga.isLocal() -> -2
                else -> item.downloadCount
            },
            showTotal,
            item.sourceLanguage,
            this is LibraryGridHolder,
        )
    }

    /**
     * Called when an item is released.
     *
     * @param position The position of the released item.
     */
    override fun onItemReleased(position: Int) {
        super.onItemReleased(position)
        (adapter as? LibraryCategoryAdapter)?.libraryListener?.onItemReleased(position)
    }

    override fun onLongClick(view: View?): Boolean {
        if (!adapter.isLongPressDragEnabled) {
            return super.onLongClick(view)
        }
        val position = flexibleAdapterPosition
        val manga = (adapter.getItem(position) as? LibraryItem)?.manga ?: return false
        return if (!isDraggable && !manga.isBlank() && !manga.isHidden()) {
            adapter.mItemLongClickListener.onItemLongClick(position)
            toggleActivation()
            true
        } else {
            super.onLongClick(view)
            false
        }
    }
}
