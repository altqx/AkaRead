package app.akaread.ui.library

import android.content.Context
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import app.akaread.di.fromAppGraph
import eu.davidea.flexibleadapter.FlexibleAdapter
import eu.davidea.flexibleadapter.items.AbstractSectionableItem
import eu.davidea.flexibleadapter.items.IFilterable
import eu.davidea.flexibleadapter.items.IFlexible
import app.akaread.R
import app.akaread.data.database.models.LibraryManga
import app.akaread.data.preference.PreferencesHelper
import app.akaread.source.LocalSource
import app.akaread.source.SourceManager
import app.akaread.ui.library.search.QueryNode
import app.akaread.ui.library.search.matches
import app.akaread.util.lang.toNormalized
import app.akaread.util.view.groupEdges
import app.akaread.widget.AutofitRecyclerView

class LibraryItem(
    val manga: LibraryManga,
    header: LibraryHeaderItem,
    private val context: Context?,
) : AbstractSectionableItem<LibraryHolder, LibraryHeaderItem>(header),
    IFilterable<String> {
    var downloadCount = -1
    var unreadType = 2
    var sourceLanguage: String? = null
    var filter = ""

    val sourceName: String by lazy { sourceManager.getOrStub(manga.source).name }

    internal fun searchLanguage(): String = sourceLanguage ?: sourceManager.getOrStub(manga.source).lang

    override fun getLayoutRes(): Int =
        if (libraryLayout == LAYOUT_LIST || manga.isBlank()) {
            R.layout.manga_list_item
        } else {
            R.layout.manga_grid_item
        }

    override fun createViewHolder(
        view: View,
        adapter: FlexibleAdapter<IFlexible<RecyclerView.ViewHolder>>,
    ): LibraryHolder {
        val parent = adapter.recyclerView
        return if (parent is AutofitRecyclerView) {
            val libraryLayout = libraryLayout
            val isFixedSize = uniformSize
            if (libraryLayout == LAYOUT_LIST || manga.isBlank()) {
                LibraryListHolder(view, adapter as LibraryCategoryAdapter)
            } else {
                val gridHolder =
                    LibraryGridHolder(
                        view,
                        adapter as LibraryCategoryAdapter,
                        libraryLayout,
                        isFixedSize,
                        parent.layoutManager is StaggeredGridLayoutManager,
                    )
                if (!isFixedSize) {
                    gridHolder.setFreeformCoverRatio(manga, parent)
                }
                gridHolder
            }
        } else {
            LibraryListHolder(view, adapter as LibraryCategoryAdapter)
        }
    }

    override fun bindViewHolder(
        adapter: FlexibleAdapter<IFlexible<RecyclerView.ViewHolder>>,
        holder: LibraryHolder,
        position: Int,
        payloads: MutableList<Any?>?,
    ) {
        if (holder is LibraryGridHolder && !holder.fixedSize) {
            holder.setFreeformCoverRatio(manga, adapter.recyclerView as? AutofitRecyclerView)
        }
        holder.onSetValues(this)
        (holder as? LibraryGridHolder)?.setSelected(adapter.isSelected(position))
        if (holder is LibraryListHolder) {
            val (setTop, setBottom) = groupEdges(adapter, position) { it is LibraryItem }
            holder.setCorners(setTop, setBottom)
        }
        val layoutParams = holder.itemView.layoutParams as? StaggeredGridLayoutManager.LayoutParams
        layoutParams?.isFullSpan = manga.isBlank()
        if (libraryLayout == LAYOUT_COVER_ONLY_GRID) {
            holder.itemView.tooltipText = manga.title
        }
    }

    /**
     * Returns true if this item is draggable.
     */
    override fun isDraggable(): Boolean = !manga.isBlank() && header.category.isDragAndDrop

    override fun isEnabled(): Boolean = !manga.isBlank()

    override fun isSelectable(): Boolean = !manga.isBlank()

    /**
     * Filters a manga depending on a query.
     *
     * @param constraint the query to apply.
     * @return true if the manga should be included, false otherwise.
     */
    override fun filter(constraint: String): Boolean {
        filter = constraint
        if (manga.isBlank() && manga.title.isBlank()) {
            return constraint.isEmpty()
        }
        return cachedQueryNode(constraint).matches(this)
    }

    fun filter(query: QueryNode): Boolean {
        if (manga.isBlank() && manga.title.isBlank()) {
            return query == QueryNode.from("")
        }
        return query.matches(this)
    }

    internal fun matchesSourceName(value: String): Boolean =
        sourceName.toNormalized().contains(value, ignoreCase = true) ||
            (value.equals("local", ignoreCase = true) && manga.source == LocalSource.ID)

    internal fun matchesGenreOrType(value: String): Boolean =
        manga.genres.any { it.toNormalized().contains(value, ignoreCase = true) } ||
            matchesSeriesType(value)

    internal fun matchesSeriesType(value: String): Boolean {
        val seriesType = context?.let { manga.seriesType(it, sourceManager) } ?: return false
        return seriesType.toNormalized().contains(value, ignoreCase = true)
    }

    override fun equals(other: Any?): Boolean {
        if (other is LibraryItem) {
            return manga.id == other.manga.id && manga.category == other.manga.category
        }
        return false
    }

    override fun hashCode(): Int {
        var result = manga.id!!.hashCode()
        result = 31 * result + (header?.hashCode() ?: 0)
        return result
    }

    companion object {
        const val LAYOUT_LIST = 0
        const val LAYOUT_COMPACT_GRID = 1
        const val LAYOUT_COMFORTABLE_GRID = 2
        const val LAYOUT_COVER_ONLY_GRID = 3

        private val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }
        private val sourceManager: SourceManager by fromAppGraph { it.sourceManager }

        /**
         * Read on every view type lookup and bind, so they're kept as a snapshot rather than
         * hitting shared prefs each time. [updateDisplayPrefs] refreshes them when they change.
         */
        var libraryLayout = preferences.libraryLayout().get()
            private set
        var uniformSize = preferences.uniformGrid().get()
            private set
        var hideReadingButton = preferences.hideStartReadingButton().get()
            private set
        var showSourceBadge = preferences.sourceBadge().get()
            private set

        @Volatile
        private var lastQueryCache: Pair<String, QueryNode>? = null

        private fun cachedQueryNode(constraint: String): QueryNode {
            val cached = lastQueryCache
            if (cached != null && cached.first == constraint) {
                return cached.second
            }
            val parsed = QueryNode.from(constraint)
            lastQueryCache = constraint to parsed
            return parsed
        }

        fun updateDisplayPrefs() {
            libraryLayout = preferences.libraryLayout().get()
            uniformSize = preferences.uniformGrid().get()
            hideReadingButton = preferences.hideStartReadingButton().get()
            showSourceBadge = preferences.sourceBadge().get()
        }
    }
}
