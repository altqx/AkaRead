package app.akaread.ui.library

import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import coil3.dispose
import app.akaread.R
import app.akaread.data.image.coil.loadManga
import app.akaread.databinding.MangaListItemBinding
import app.akaread.util.lang.highlightText
import app.akaread.util.system.dpToPx
import app.akaread.util.system.getResourceColor
import app.akaread.util.view.makeContainerShape
import app.akaread.util.view.setCards

/**
 * Class used to hold the displayed data of a manga in the library, like the cover or the binding.title.
 * All the elements from the layout file "item_library_list" are available in this class.
 *
 * @param view the inflated view for this holder.
 * @param adapter the adapter handling this holder.
 * @constructor creates a new library holder.
 */

class LibraryListHolder(
    private val view: View,
    adapter: LibraryCategoryAdapter,
) : LibraryHolder(view, adapter) {
    private val binding = MangaListItemBinding.bind(view)

    private var authorArtist = ""
    private var filter = ""
    private var transitionMangaId: Long? = null

    private val updateSubtitle =
        Runnable {
            val hasAuthorInFilter = filter.isNotBlank() && authorArtist.contains(filter, true)
            val showSubtitle =
                (binding.title.lineCount <= 1 || hasAuthorInFilter) && authorArtist.isNotBlank()
            if (binding.subtitle.isVisible != showSubtitle) {
                binding.subtitle.isVisible = showSubtitle
            }
            val maxLines = if (hasAuthorInFilter) 1 else 2
            if (binding.title.maxLines != maxLines) {
                binding.title.maxLines = maxLines
            }
        }

    init {
        binding.unreadDownloadBadge.badgeView.libraryColors = adapter.colors
        binding.playLayout.setOnClickListener { playButtonClicked() }
        binding.playLayout.setOnLongClickListener { itemView.performLongClick() }
    }

    /**
     * Method called from [LibraryCategoryAdapter.onBindViewHolder]. It updates the data for this
     * holder with the given manga.
     *
     * @param item the manga item to bind.
     */
    override fun onSetValues(item: LibraryItem) {
        binding.title.removeCallbacks(updateSubtitle)
        setCards(adapter.showOutline, binding.card, binding.unreadDownloadBadge.root)
        applyListCardStyle(LibraryItem.libraryLayout == LibraryItem.LAYOUT_LIST)
        binding.title.isVisible = true
        binding.constraintLayout.minHeight = 56.dpToPx
        if (item.manga.isBlank()) {
            binding.constraintLayout.minHeight = 0
            binding.constraintLayout.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                height = ViewGroup.MarginLayoutParams.WRAP_CONTENT
            }
            if (item.manga.status == -1) {
                binding.title.text = null
                binding.title.isVisible = false
            } else {
                binding.title.text =
                    itemView.context.getString(
                        if (adapter.hasActiveFilters) {
                            R.string.no_matches_for_filters_short
                        } else {
                            R.string.category_is_empty
                        },
                    )
            }
            binding.title.textAlignment = View.TEXT_ALIGNMENT_CENTER
            binding.card.isVisible = false
            binding.unreadDownloadBadge.badgeView.isVisible = false
            binding.padding.isVisible = false
            binding.subtitle.isVisible = false
            binding.playLayout.isVisible = false
            return
        }
        binding.constraintLayout.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            height = 52.dpToPx
        }
        binding.padding.isVisible = true
        binding.card.isVisible = true
        binding.title.textAlignment = View.TEXT_ALIGNMENT_TEXT_START

        // Only the view that started a transition keeps a name, dropped once it shows another manga
        if (transitionMangaId != null && transitionMangaId != item.manga.id) {
            binding.playButton.transitionName = null
            transitionMangaId = null
        }

        // Update the binding.title of the manga.
        binding.title.text = item.manga.title.highlightText(item.filter, color)
        setUnreadBadge(binding.unreadDownloadBadge.badgeView, item)
        setSourceBadge(binding.sourceBadge, item)
        binding.playLayout.isVisible = item.manga.unread > 0 && !LibraryItem.hideReadingButton

        filter = item.filter
        authorArtist =
            if (item.manga.author == item.manga.artist || item.manga.artist.isNullOrBlank()) {
                item.manga.author?.trim() ?: ""
            } else {
                listOfNotNull(
                    item.manga.author
                        ?.trim()
                        ?.takeIf { it.isNotBlank() },
                    item.manga.artist
                        ?.trim()
                        ?.takeIf { it.isNotBlank() },
                ).joinToString(", ")
            }

        binding.subtitle.text = authorArtist.highlightText(filter, color)
        binding.title.maxLines = 2
        if (authorArtist.isBlank()) {
            binding.subtitle.isVisible = false
        } else {
            binding.title.post(updateSubtitle)
        }

        // Update the cover.
        binding.coverThumbnail.dispose()
        binding.coverThumbnail.loadManga(item.manga)
    }

    /**
     * The blank placeholder row reuses this layout even while the library is shown in grid mode,
     * where it should stay flat like before rather than pick up the list's card styling.
     */
    private fun applyListCardStyle(isListMode: Boolean) {
        binding.listCard.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            val margin = if (isListMode) 10.dpToPx else 0
            marginStart = margin
            marginEnd = margin
        }
        if (isListMode) {
            binding.listCard.setCardBackgroundColor(itemView.context.getResourceColor(R.attr.colorSurfaceContainerLowest))
        } else {
            binding.listCard.setCardBackgroundColor(Color.TRANSPARENT)
            binding.listCard.cardElevation = 0f
            binding.listCard.strokeWidth = 0
        }
    }

    /** Merges consecutive rows in the same category into one rounded card, like ChapterHolder does for chapters. */
    fun setCorners(
        top: Boolean,
        bottom: Boolean,
    ) {
        if (LibraryItem.libraryLayout != LibraryItem.LAYOUT_LIST) return
        binding.listCard.shapeAppearanceModel =
            binding.listCard.makeContainerShape(top, bottom, clipContentTo = binding.constraintLayout)
    }

    private fun playButtonClicked() {
        val manga = (adapter.getItem(flexibleAdapterPosition) as? LibraryItem)?.manga
        transitionMangaId = manga?.id
        binding.playButton.transitionName = "library chapter ${manga?.id ?: bindingAdapterPosition} transition"
        adapter.libraryListener?.startReading(flexibleAdapterPosition, binding.playButton)
    }

    override fun onActionStateChanged(
        position: Int,
        actionState: Int,
    ) {
        super.onActionStateChanged(position, actionState)
        if (actionState == 2) {
            binding.card.isDragged = true
        }
    }

    override fun onItemReleased(position: Int) {
        super.onItemReleased(position)
        binding.card.isDragged = false
    }
}
