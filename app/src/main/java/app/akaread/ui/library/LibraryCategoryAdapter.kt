package app.akaread.ui.library

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import app.akaread.di.fromAppGraph
import eu.davidea.flexibleadapter.FlexibleAdapter
import eu.davidea.flexibleadapter.items.IFlexible
import app.akaread.R
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Manga
import app.akaread.data.preference.PreferencesHelper
import app.akaread.ui.library.search.QueryNode
import app.akaread.ui.library.search.matches
import app.akaread.util.lang.chop
import app.akaread.util.lang.removeArticles
import app.akaread.util.system.isLTR
import app.akaread.util.system.timeSpanFromNow
import app.akaread.util.system.withDefContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.Locale

/**
 * Adapter storing a list of manga in a certain category.
 *
 * @param view the fragment containing this adapter.
 */
class LibraryCategoryAdapter(
    val controller: LibraryController?,
) : FlexibleAdapter<IFlexible<*>>(null, controller, true) {
    val sourceManager by fromAppGraph { it.sourceManager }

    private val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }

    private val db: DatabaseHelper by fromAppGraph { it.databaseHelper }

    private val bubbleMetadataScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    internal val bubbleMetadataCache: LibraryBubbleMetadataCache by lazy {
        LibraryBubbleMetadataCache(
            loadLastFetchedByMangaId = ::loadLastFetchedByMangaId,
            loadLastReadByMangaId = ::loadLastReadByMangaId,
            loadPrimaryCategoryByMangaId = ::loadPrimaryCategoryByMangaId,
            scope = bubbleMetadataScope,
        )
    }

    var showNumber = preferences.categoryNumberOfItems().get()

    var showOutline = preferences.outlineOnCovers().get()

    /** Shared by every holder, rather than each of them resolving the same attrs. */
    val colors by lazy { LibraryColors(recyclerView.context) }

    /** Source badge icons, cached per source id for all holders. */
    val sourceIcons by lazy {
        LibrarySourceIconCache(sourceManager) {
            // Icons load off the main thread; rebind so visible badges pick them up.
            // Posted to the RecyclerView's queue so this never lands mid-layout.
            recyclerView.post {
                if (recyclerView.isAttachedToWindow) notifyDataSetChanged()
            }
        }
    }

    private var lastCategory = ""

    val hasActiveFilters: Boolean
        get() = controller?.hasActiveFilters == true

    init {
        setDisplayHeadersAtStartUp(true)
    }

    /**
     * The number of manga in each category.
     */
    var itemsPerCategory: Map<Int, Int> = emptyMap()

    /**
     * The list of manga in this category.
     */
    private var mangas: List<LibraryItem> = emptyList()

    val libraryListener: LibraryListener? = controller

    val isSingleCategory
        get() = controller?.singleCategory == true || controller?.presenter?.showAllCategories == false

    /**
     * Sets a list of manga in the adapter.
     *
     * @param list the list to set.
     */
    fun setItems(list: List<LibraryItem>) {
        // A copy of manga always unfiltered.
        mangas = list.toList()

        performFilter()
    }

    private fun setItemsPerCategoryMap() {
        val controller = controller ?: return
        itemsPerCategory =
            headerItems.associate { header ->
                (header as LibraryHeaderItem).catId to
                    controller.presenter.getItemCountInCategories(header.catId)
            }
    }

    /**
     * Returns the position in the adapter for the given manga.
     *
     * @param manga the manga to find.
     */
    fun indexOf(categoryOrder: Int): Int =
        currentItems.indexOfFirst {
            if (it is LibraryHeaderItem) {
                it.category.order == categoryOrder
            } else {
                false
            }
        }

    /**
     * Returns the position in the adapter for the given manga.
     *
     * @param manga the manga to find.
     */
    fun findCategoryHeader(catId: Int): LibraryHeaderItem? =
        currentItems.find {
            (it is LibraryHeaderItem) && it.category.id == catId
        } as? LibraryHeaderItem

    /**
     * Returns the position in the adapter for the given manga.
     *
     * @param manga the manga to find.
     */
    fun indexOf(manga: Manga): Int =
        currentItems.indexOfFirst {
            if (it is LibraryItem) {
                it.manga.id == manga.id
            } else {
                false
            }
        }

    fun getHeaderPositions(): List<Int> =
        currentItems.mapIndexedNotNull { index, it ->
            if (it is LibraryHeaderItem) {
                index
            } else {
                null
            }
        }

    /**
     * Returns the position in the adapter for the given manga.
     *
     * @param manga the manga to find.
     */
    fun allIndexOf(manga: Manga): List<Int> =
        currentItems.mapIndexedNotNull { index, it ->
            if (it is LibraryItem && it.manga.id == manga.id) {
                index
            } else {
                null
            }
        }

    private fun performFilter() {
        runBlocking { performFilterAsync() }
    }

    suspend fun performFilterAsync() {
        val s = getFilter(String::class.java)
        if (s.isNullOrBlank()) {
            if (mangas.firstOrNull()?.filter?.isNotBlank() == true) {
                mangas.forEach { it.filter = "" }
            }
            updateDataSet(mangas)
        } else {
            val filteredManga =
                withDefContext {
                    val queryNode = QueryNode.from(s)
                    mangas.forEach { it.filter = s }
                    mangas.filter { item ->
                        if (item.manga.isBlank() && item.manga.title.isBlank()) {
                            false
                        } else {
                            queryNode.matches(item)
                        }
                    }
                }
            if (filteredManga.isEmpty() && controller?.presenter?.showAllCategories == false) {
                val catId = mangas.firstOrNull()?.let { it.header?.catId ?: it.manga.category }
                val blankItem = catId?.let { controller.presenter.blankItem(it) }
                updateDataSet(blankItem ?: emptyList())
            } else {
                updateDataSet(filteredManga)
            }
        }
        isLongPressDragEnabled = libraryListener?.canDrag() == true && s.isNullOrBlank()
        setItemsPerCategoryMap()
        prefetchBubbleMetadata()
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        super.onDetachedFromRecyclerView(recyclerView)
        bubbleMetadataCache.clear()
    }

    private fun currentMangaIds(): List<Long> =
        mangas.mapNotNull { item ->
            if (item.manga.isBlank()) null else item.manga.id
        }.distinct()

    private fun prefetchBubbleMetadata() {
        val sortModes = hashSetOf<LibrarySort>()
        var hasDynamic = false
        mangas.forEach { item ->
            val category = item.header?.category ?: return@forEach
            sortModes.add(category.sortingMode() ?: LibrarySort.DragAndDrop)
            if (category.isDynamic) hasDynamic = true
        }
        bubbleMetadataCache.onDatasetChanged(
            mangaIds = currentMangaIds(),
            sortModes = sortModes,
            hasDynamicCategory = hasDynamic,
        )
    }

    private fun loadLastFetchedByMangaId(mangaIds: List<Long>): Map<Long, Long> {
        val result = HashMap<Long, Long>(mangaIds.size)
        // SQLite limits bound parameters to 999 prior to 3.32 (API 30).
        mangaIds.chunked(SQLITE_BIND_CHUNK).forEach { chunk ->
            db.getChapters(chunk).executeAsBlocking().forEach { chapter ->
                val mangaId = chapter.manga_id ?: return@forEach
                val prev = result[mangaId]
                if (prev == null || chapter.date_fetch > prev) {
                    result[mangaId] = chapter.date_fetch
                }
            }
        }
        return result
    }

    private fun loadLastReadByMangaId(mangaIds: List<Long>): Map<Long, Long> {
        val histories = db.getAllHistory().executeAsBlocking()
        if (histories.isEmpty()) return emptyMap()
        val lastReadByChapterId = HashMap<Long, Long>(histories.size)
        histories.forEach { history ->
            val prev = lastReadByChapterId[history.chapter_id]
            if (prev == null || history.last_read > prev) {
                lastReadByChapterId[history.chapter_id] = history.last_read
            }
        }
        val result = HashMap<Long, Long>()
        mangaIds.chunked(SQLITE_BIND_CHUNK).forEach { chunk ->
            db.getChapters(chunk).executeAsBlocking().forEach { chapter ->
                val chapterId = chapter.id ?: return@forEach
                val lastRead = lastReadByChapterId[chapterId] ?: return@forEach
                val mangaId = chapter.manga_id ?: return@forEach
                val prev = result[mangaId]
                if (prev == null || lastRead > prev) {
                    result[mangaId] = lastRead
                }
            }
        }
        return result
    }

    private fun loadPrimaryCategoryByMangaId(): Map<Long, String> {
        val categoriesById =
            db.getCategories().executeAsBlocking().mapNotNull { category ->
                val id = category.id ?: return@mapNotNull null
                id to category.name
            }.toMap()
        if (categoriesById.isEmpty()) return emptyMap()
        val result = HashMap<Long, String>()
        db.getAllMangaCategories().executeAsBlocking().forEach { link ->
            if (!result.containsKey(link.manga_id)) {
                categoriesById[link.category_id]?.let { name ->
                    result[link.manga_id] = name
                }
            }
        }
        return result
    }

    private fun getFirstLetter(name: String): String {
        val letter = name.firstOrNull() ?: '#'
        return if (letter.isLetter()) getFirstChar(name) else "#"
    }

    private fun getFirstChar(string: String): String {
        val chars = string.codePoints().toArray().firstOrNull() ?: return ""
        val char = Character.toChars(chars)
        return String(char).uppercase(Locale.US)
    }

    override fun onCreateBubbleText(position: Int): String {
        val context = recyclerView.context
        if (position == itemCount - 1) return context.getString(R.string.bottom)
        return when (val item: IFlexible<*>? = getItem(position)) {
            is LibraryHeaderItem -> {
                vibrateOnCategoryChange(item.category.name)
                item.category.name
            }
            is LibraryItem -> {
                val text =
                    if (item.manga.isBlank()) {
                        return item.header
                            ?.category
                            ?.name
                            .orEmpty()
                    } else {
                        when (getSort(position)) {
                            LibrarySort.DragAndDrop -> {
                                if (item.header.category.isDynamic) {
                                    val id = item.manga.id
                                    if (id != null) {
                                        bubbleMetadataCache.ensureLoadedForSort(
                                            sort = LibrarySort.DragAndDrop,
                                            isDynamicCategory = true,
                                            mangaIdsProvider = ::currentMangaIds,
                                        )
                                    }
                                    val category = id?.let(bubbleMetadataCache::primaryCategoryName)
                                    category ?: context.getString(R.string.default_value)
                                } else {
                                    val title = item.manga.title
                                    if (preferences.removeArticles().get()) {
                                        title.removeArticles().chop(15)
                                    } else {
                                        title.take(10)
                                    }
                                }
                            }
                            LibrarySort.DateFetched -> {
                                val id = item.manga.id ?: return ""
                                bubbleMetadataCache.ensureLoadedForSort(
                                    sort = LibrarySort.DateFetched,
                                    isDynamicCategory = false,
                                    mangaIdsProvider = ::currentMangaIds,
                                )
                                val last =
                                    bubbleMetadataCache.lastFetched(id)
                                        ?: item.manga.latestUpload.takeIf { it > 0L }
                                context.timeSpanFromNow(R.string.fetched_, last ?: 0, preferences)
                            }
                            LibrarySort.LastRead -> {
                                val id = item.manga.id ?: return ""
                                bubbleMetadataCache.ensureLoadedForSort(
                                    sort = LibrarySort.LastRead,
                                    isDynamicCategory = false,
                                    mangaIdsProvider = ::currentMangaIds,
                                )
                                val last = bubbleMetadataCache.lastRead(id)
                                context.timeSpanFromNow(R.string.read_, last ?: 0, preferences)
                            }
                            LibrarySort.Unread -> {
                                val unread = item.manga.unread
                                if (unread > 0) {
                                    context.getString(R.string._unread, unread)
                                } else {
                                    context.getString(R.string.read)
                                }
                            }
                            LibrarySort.TotalChapters -> {
                                val total = item.manga.totalChapters
                                if (total > 0) {
                                    recyclerView.resources.getQuantityString(
                                        R.plurals.chapters_plural,
                                        total,
                                        total,
                                    )
                                } else {
                                    "N/A"
                                }
                            }
                            LibrarySort.LatestChapter -> {
                                context.timeSpanFromNow(R.string.updated_, item.manga.latestUpload, preferences)
                            }
                            LibrarySort.LastUpdate -> {
                                context.timeSpanFromNow(R.string.updated_, item.manga.last_update, preferences)
                            }
                            LibrarySort.TrackerMean -> {
                                if (item.manga.score > 0f) {
                                    String.format(java.util.Locale.getDefault(), "%.1f", item.manga.score)
                                } else {
                                    "N/A"
                                }
                            }
                            LibrarySort.Random -> context.getString(R.string.random)
                            LibrarySort.DateAdded -> {
                                context.timeSpanFromNow(R.string.added_, item.manga.date_added, preferences)
                            }
                            LibrarySort.Title -> {
                                val title =
                                    if (preferences.removeArticles().get()) {
                                        item.manga.title.removeArticles()
                                    } else {
                                        item.manga.title
                                    }
                                getFirstLetter(title)
                            }
                            LibrarySort.Author -> {
                                getFirstLetter(item.manga.author ?: return "")
                            }
                        }
                    }
                if (!isSingleCategory) {
                    vibrateOnCategoryChange(
                        item.header
                            ?.category
                            ?.name
                            .orEmpty(),
                    )
                }
                when {
                    isSingleCategory -> text
                    recyclerView.resources.isLTR ->
                        text + " - " +
                            item.header
                                ?.category
                                ?.name
                                .orEmpty()
                    else ->
                        item.header
                            ?.category
                            ?.name
                            .orEmpty() + " - " + text
                }
            }
            else -> ""
        }
    }

    private fun vibrateOnCategoryChange(categoryName: String) {
        if (categoryName != lastCategory) {
            lastCategory = categoryName
            recyclerView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
    }

    private fun getSort(position: Int): LibrarySort {
        val header = (getItem(position) as? LibraryItem)?.header
        return header?.category?.sortingMode() ?: LibrarySort.DragAndDrop
    }

    interface LibraryListener {
        fun startReading(
            position: Int,
            view: View?,
        )

        fun onItemReleased(position: Int)

        fun canDrag(): Boolean

        fun updateCategory(position: Int): Boolean

        fun sortCategory(
            catId: Int,
            sortBy: Char,
        )

        fun selectAll(position: Int)

        fun allSelected(position: Int): Boolean

        fun toggleCategoryVisibility(position: Int)

        fun manageCategory(position: Int)

        fun globalSearch(query: String)
    }

    private companion object {
        const val SQLITE_BIND_CHUNK = 500
    }
}

internal class LibraryBubbleMetadataCache(
    private val loadLastFetchedByMangaId: (List<Long>) -> Map<Long, Long>,
    private val loadLastReadByMangaId: (List<Long>) -> Map<Long, Long>,
    private val loadPrimaryCategoryByMangaId: () -> Map<Long, String>,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    @Volatile
    private var lastFetchedByMangaId: Map<Long, Long> = emptyMap()

    @Volatile
    private var lastReadByMangaId: Map<Long, Long> = emptyMap()

    @Volatile
    private var primaryCategoryByMangaId: Map<Long, String> = emptyMap()

    @Volatile
    private var datasetGeneration: Long = 0L

    @Volatile
    private var dateFetchedRequestedGen: Long = -1L

    @Volatile
    private var lastReadRequestedGen: Long = -1L

    @Volatile
    private var primaryCategoryRequestedGen: Long = -1L

    private var dateFetchedJob: Job? = null
    private var lastReadJob: Job? = null
    private var primaryCategoryJob: Job? = null

    fun onDatasetChanged(
        mangaIds: List<Long>,
        sortModes: Set<LibrarySort>,
        hasDynamicCategory: Boolean,
    ) {
        val gen = ++datasetGeneration
        if (LibrarySort.DateFetched in sortModes) {
            launchDateFetched(gen, mangaIds)
        }
        if (LibrarySort.LastRead in sortModes) {
            launchLastRead(gen, mangaIds)
        }
        if (hasDynamicCategory && LibrarySort.DragAndDrop in sortModes) {
            launchPrimaryCategory(gen, mangaIds)
        }
    }

    fun ensureLoadedForSort(
        sort: LibrarySort,
        isDynamicCategory: Boolean,
        mangaIdsProvider: () -> List<Long>,
    ) {
        val gen = datasetGeneration
        when (sort) {
            LibrarySort.DateFetched ->
                if (dateFetchedRequestedGen != gen) {
                    launchDateFetched(gen, mangaIdsProvider())
                }
            LibrarySort.LastRead ->
                if (lastReadRequestedGen != gen) {
                    launchLastRead(gen, mangaIdsProvider())
                }
            LibrarySort.DragAndDrop ->
                if (isDynamicCategory && primaryCategoryRequestedGen != gen) {
                    launchPrimaryCategory(gen, mangaIdsProvider())
                }
            else -> Unit
        }
    }

    fun lastFetched(mangaId: Long): Long? = lastFetchedByMangaId[mangaId]

    fun lastRead(mangaId: Long): Long? = lastReadByMangaId[mangaId]

    fun primaryCategoryName(mangaId: Long): String? = primaryCategoryByMangaId[mangaId]

    fun clear() {
        dateFetchedJob?.cancel()
        lastReadJob?.cancel()
        primaryCategoryJob?.cancel()
        dateFetchedJob = null
        lastReadJob = null
        primaryCategoryJob = null
    }

    private fun launchDateFetched(
        generation: Long,
        mangaIds: List<Long>,
    ) {
        dateFetchedRequestedGen = generation
        dateFetchedJob?.cancel()
        if (mangaIds.isEmpty()) {
            lastFetchedByMangaId = emptyMap()
            return
        }
        dateFetchedJob =
            scope.launch(ioDispatcher) {
                val loaded = loadLastFetchedByMangaId(mangaIds)
                if (datasetGeneration == generation) {
                    lastFetchedByMangaId = loaded
                }
            }
    }

    private fun launchLastRead(
        generation: Long,
        mangaIds: List<Long>,
    ) {
        lastReadRequestedGen = generation
        lastReadJob?.cancel()
        if (mangaIds.isEmpty()) {
            lastReadByMangaId = emptyMap()
            return
        }
        lastReadJob =
            scope.launch(ioDispatcher) {
                val loaded = loadLastReadByMangaId(mangaIds)
                if (datasetGeneration == generation) {
                    lastReadByMangaId = loaded
                }
            }
    }

    private fun launchPrimaryCategory(
        generation: Long,
        mangaIds: List<Long>,
    ) {
        primaryCategoryRequestedGen = generation
        primaryCategoryJob?.cancel()
        if (mangaIds.isEmpty()) {
            primaryCategoryByMangaId = emptyMap()
            return
        }
        primaryCategoryJob =
            scope.launch(ioDispatcher) {
                val loaded = loadPrimaryCategoryByMangaId()
                if (datasetGeneration == generation) {
                    primaryCategoryByMangaId = loaded
                }
            }
    }
}
