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
import app.akaread.data.database.models.Manga
import app.akaread.data.preference.PreferencesHelper
import app.akaread.source.LocalSource
import app.akaread.source.SourceManager
import app.akaread.ui.library.search.QueryNode
import app.akaread.ui.library.search.matches
import app.akaread.util.lang.toNormalized
import app.akaread.util.view.groupEdges
import app.akaread.widget.AutofitRecyclerView
import eu.kanade.tachiyomi.source.model.SManga
import java.util.Locale

internal class MangaSearchCache(
    private val resolveSeriesType: (rawGenre: String?, locale: Locale) -> String? = { _, _ -> null },
) {
    private class Snapshot<R, V>(
        val raw: R,
        val value: V,
    )

    internal class SeriesTypeSnapshot(
        val rawGenre: String?,
        val locale: Locale,
        val value: String?,
    )

    @Volatile private var titleSnap: Snapshot<String, String>? = null

    @Volatile private var altTitlesSnap: Snapshot<List<String>, List<String>>? = null

    @Volatile private var authorSnap: Snapshot<String?, String?>? = null

    @Volatile private var artistSnap: Snapshot<String?, String?>? = null

    @Volatile private var descriptionSnap: Snapshot<String?, String?>? = null

    @Volatile private var notesSnap: Snapshot<String, String>? = null

    @Volatile private var genresSnap: Snapshot<String?, List<String>>? = null

    @Volatile private var seriesTypeSnap: SeriesTypeSnapshot? = null

    @Volatile private var extraInfoSnap: Snapshot<List<SManga.ExtraInfo>, List<Pair<String, String>>>? = null

    @Volatile internal var primaryLangSnap: SeriesTypeSnapshot? = null

    @Volatile internal var primaryLangTerms: Any? = null

    @Volatile internal var origLangSnap: SeriesTypeSnapshot? = null

    @Volatile internal var origLangTerms: Any? = null

    fun normalizedTitle(manga: Manga): String {
        val raw = manga.title
        val snap = titleSnap
        if (snap != null && snap.raw === raw) return snap.value
        val normalized = raw.toNormalized()
        titleSnap = Snapshot(raw, normalized)
        return normalized
    }

    fun normalizedAltTitles(manga: Manga): List<String> {
        val raw = manga.altTitles
        if (raw.isEmpty()) return emptyList()
        val snap = altTitlesSnap
        if (snap != null && snap.raw === raw) return snap.value
        val normalized = raw.map { it.toNormalized() }
        altTitlesSnap = Snapshot(raw, normalized)
        return normalized
    }

    fun normalizedAuthor(manga: Manga): String? {
        val raw = manga.author
        val snap = authorSnap
        if (snap != null && snap.raw === raw) return snap.value
        val normalized = raw?.toNormalized()
        authorSnap = Snapshot(raw, normalized)
        return normalized
    }

    fun normalizedArtist(manga: Manga): String? {
        val raw = manga.artist
        val snap = artistSnap
        if (snap != null && snap.raw === raw) return snap.value
        val normalized = raw?.toNormalized()
        artistSnap = Snapshot(raw, normalized)
        return normalized
    }

    fun normalizedDescription(manga: Manga): String? {
        val raw = manga.description
        val snap = descriptionSnap
        if (snap != null && snap.raw === raw) return snap.value
        val normalized = raw?.toNormalized()
        descriptionSnap = Snapshot(raw, normalized)
        return normalized
    }

    fun normalizedNotes(manga: Manga): String {
        val raw = manga.notes
        if (raw.isEmpty()) return ""
        val snap = notesSnap
        if (snap != null && snap.raw === raw) return snap.value
        val normalized = raw.toNormalized()
        notesSnap = Snapshot(raw, normalized)
        return normalized
    }

    fun normalizedGenres(manga: Manga): List<String> {
        val raw = manga.genre
        val snap = genresSnap
        if (snap != null && snap.raw === raw) return snap.value
        val parsed =
            if (raw.isNullOrBlank()) {
                emptyList()
            } else {
                raw.split(",").mapNotNull { tag ->
                    val trimmed = tag.trim()
                    if (trimmed.isEmpty()) null else trimmed.toNormalized()
                }
            }
        genresSnap = Snapshot(raw, parsed)
        return parsed
    }

    fun normalizedSeriesType(manga: Manga): String? {
        val raw = manga.genre
        val locale = Locale.getDefault()
        val snap = seriesTypeSnap
        if (snap != null && snap.rawGenre === raw && snap.locale == locale) return snap.value
        val resolved = resolveSeriesType(raw, locale)
        seriesTypeSnap = SeriesTypeSnapshot(raw, locale, resolved)
        return resolved
    }

    fun normalizedExtraInfo(manga: Manga): List<Pair<String, String>> {
        val raw = manga.extraInfo
        if (raw.isEmpty()) return emptyList()
        val snap = extraInfoSnap
        if (snap != null && snap.raw === raw) return snap.value
        val normalized = raw.map { it.label.toNormalized() to it.value.toNormalized() }
        extraInfoSnap = Snapshot(raw, normalized)
        return normalized
    }
}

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
    private val normalizedSourceName: String by lazy { sourceName.toNormalized() }
    private val lazySourceLanguage: String by lazy { sourceManager.getOrStub(manga.source).lang }

    internal val searchCache =
        MangaSearchCache { _, _ ->
            context?.let { manga.seriesType(it, sourceManager) }?.toNormalized()
        }

    internal fun searchLanguage(): String = sourceLanguage ?: lazySourceLanguage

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
        normalizedSourceName.contains(value, ignoreCase = true) ||
            (value.equals("local", ignoreCase = true) && manga.source == LocalSource.ID)

    internal fun matchesGenreOrType(value: String): Boolean {
        val genres = searchCache.normalizedGenres(manga)
        for (i in genres.indices) {
            if (genres[i].contains(value, ignoreCase = true)) return true
        }
        return matchesSeriesType(value)
    }

    internal fun matchesSeriesType(value: String): Boolean {
        val seriesType = searchCache.normalizedSeriesType(manga) ?: return false
        return seriesType.contains(value, ignoreCase = true)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other is LibraryItem) {
            return manga.id == other.manga.id &&
                manga.category == other.manga.category &&
                header == other.header
        }
        return false
    }

    override fun hashCode(): Int {
        var result = manga.id?.hashCode() ?: 0
        result = 31 * result + manga.category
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
