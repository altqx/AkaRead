package app.akaread.data.readinglist

import app.akaread.core.common.Clock
import app.akaread.core.common.SystemClock
import app.akaread.data.preference.PreferenceStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

data class LibrarySeriesRef(
    val mangaId: Long,
    val title: String,
    val altTitles: List<String> = emptyList(),
    val trackerIds: Map<String, String> = emptyMap(),
)

data class LibraryChapterRef(
    val chapterId: Long,
    val mangaId: Long,
    val chapterNumber: Float,
    val name: String = "",
    val read: Boolean = false,
)

data class ReadingListChapterTarget(
    val listId: String,
    val entryIndex: Int,
    val entry: CblEntry,
    val mangaId: Long,
    val chapterId: Long,
)

data class RelinkResult(
    val listId: String,
    val newlyLinkedCount: Int,
    val remainingGhostCount: Int,
    val updatedList: CblReadingList,
)

class ReadingListManager(
    preferenceStore: PreferenceStore,
    private val json: Json = DEFAULT_JSON,
    private val clock: Clock = SystemClock,
) {
    private val listsPref =
        preferenceStore.getObject(
            key = KEY_READING_LISTS,
            defaultValue = emptyList<CblReadingList>(),
            serializer = { lists -> json.encodeToString(lists) },
            deserializer = { raw ->
                runCatching { json.decodeFromString<List<CblReadingList>>(raw) }.getOrDefault(emptyList())
            },
        )

    private val _listsFlow = MutableStateFlow(listsPref.get())
    val listsFlow: StateFlow<List<CblReadingList>> = _listsFlow.asStateFlow()

    fun getLists(): List<CblReadingList> = listsPref.get()

    fun getList(id: String): CblReadingList? = getLists().find { it.id == id }

    fun saveList(list: CblReadingList): CblReadingList {
        val current = getLists()
        val updated = current.filterNot { it.id == list.id } + list
        listsPref.set(updated)
        _listsFlow.value = updated
        return list
    }

    fun deleteList(id: String) {
        val updated = getLists().filterNot { it.id == id }
        listsPref.set(updated)
        _listsFlow.value = updated
    }

    fun importList(
        raw: String,
        formatHint: String? = null,
    ): CblReadingList {
        val parsed = CblReadingListParser.parse(raw, formatHint, json)
        val withStableId =
            if (parsed.id.isBlank()) {
                parsed.copy(id = "cbl-${clock.nowMillis()}")
            } else {
                parsed
            }
        return saveList(withStableId)
    }

    fun exportList(
        id: String,
        format: CblExportFormat,
    ): String? {
        val list = getList(id) ?: return null
        return when (format) {
            CblExportFormat.CBL_XML -> CblReadingListParser.exportXml(list)
            CblExportFormat.JSON_CBL_V1 -> CblReadingListParser.exportJsonCbl(list, json)
        }
    }

    fun relinkGhosts(
        listId: String,
        seriesCatalog: List<LibrarySeriesRef>,
        chapters: List<LibraryChapterRef>,
    ): RelinkResult? {
        val list = getList(listId) ?: return null
        if (list.entries.none { it.isGhost }) {
            return RelinkResult(
                listId = listId,
                newlyLinkedCount = 0,
                remainingGhostCount = 0,
                updatedList = list,
            )
        }
        val index = RelinkIndex(seriesCatalog, chapters)
        val (updatedEntries, newlyLinked) = relinkEntries(list.entries, index)

        val updatedList =
            if (newlyLinked > 0) {
                saveList(list.copy(entries = updatedEntries))
            } else {
                list
            }

        return RelinkResult(
            listId = listId,
            newlyLinkedCount = newlyLinked,
            remainingGhostCount = updatedList.ghostCount,
            updatedList = updatedList,
        )
    }

    fun relinkAllGhosts(
        seriesCatalog: List<LibrarySeriesRef>,
        chapters: List<LibraryChapterRef>,
    ): List<RelinkResult> {
        val lists = getLists()
        if (lists.isEmpty()) return emptyList()
        if (lists.none { list -> list.entries.any { it.isGhost } }) {
            return lists.map { list ->
                RelinkResult(
                    listId = list.id,
                    newlyLinkedCount = 0,
                    remainingGhostCount = 0,
                    updatedList = list,
                )
            }
        }

        val index = RelinkIndex(seriesCatalog, chapters)
        val results = ArrayList<RelinkResult>(lists.size)
        val persistedLists = ArrayList<CblReadingList>(lists.size)
        var anyChanged = false

        for (list in lists) {
            if (list.entries.none { it.isGhost }) {
                persistedLists.add(list)
                results.add(
                    RelinkResult(
                        listId = list.id,
                        newlyLinkedCount = 0,
                        remainingGhostCount = 0,
                        updatedList = list,
                    ),
                )
                continue
            }
            val (updatedEntries, newlyLinked) = relinkEntries(list.entries, index)
            val updatedList =
                if (newlyLinked > 0) {
                    anyChanged = true
                    list.copy(entries = updatedEntries)
                } else {
                    list
                }
            persistedLists.add(updatedList)
            results.add(
                RelinkResult(
                    listId = list.id,
                    newlyLinkedCount = newlyLinked,
                    remainingGhostCount = updatedList.ghostCount,
                    updatedList = updatedList,
                ),
            )
        }

        if (anyChanged) {
            listsPref.set(persistedLists)
            _listsFlow.value = persistedLists
        }
        return results
    }

    private fun relinkEntries(
        entries: List<CblEntry>,
        index: RelinkIndex,
    ): Pair<List<CblEntry>, Int> {
        var newlyLinked = 0
        val updatedEntries =
            entries.map { entry ->
                if (!entry.isGhost) return@map entry
                val matchedSeries = index.findMatchingSeries(entry) ?: return@map entry
                val matchedChapter = index.findMatchingChapter(matchedSeries.mangaId, entry) ?: return@map entry
                newlyLinked++
                entry.copy(
                    linkedMangaId = matchedSeries.mangaId,
                    linkedChapterId = matchedChapter.chapterId,
                )
            }
        return updatedEntries to newlyLinked
    }

    fun resolveNextChapter(
        listId: String,
        currentMangaId: Long,
        currentChapterId: Long,
        coreOnly: Boolean = false,
    ): ReadingListChapterTarget? =
        resolveAdjacentChapter(
            listId = listId,
            currentMangaId = currentMangaId,
            currentChapterId = currentChapterId,
            direction = 1,
            coreOnly = coreOnly,
        )

    fun resolvePreviousChapter(
        listId: String,
        currentMangaId: Long,
        currentChapterId: Long,
        coreOnly: Boolean = false,
    ): ReadingListChapterTarget? =
        resolveAdjacentChapter(
            listId = listId,
            currentMangaId = currentMangaId,
            currentChapterId = currentChapterId,
            direction = -1,
            coreOnly = coreOnly,
        )

    private fun resolveAdjacentChapter(
        listId: String,
        currentMangaId: Long,
        currentChapterId: Long,
        direction: Int,
        coreOnly: Boolean,
    ): ReadingListChapterTarget? {
        val list = getList(listId) ?: return null
        val entries = list.filteredEntries(coreOnly)
        val currentIndex =
            entries.indexOfFirst {
                it.linkedMangaId == currentMangaId && it.linkedChapterId == currentChapterId
            }
        if (currentIndex < 0) return null

        var idx = currentIndex + direction
        while (idx in entries.indices) {
            val candidate = entries[idx]
            val mangaId = candidate.linkedMangaId
            val chapterId = candidate.linkedChapterId
            if (mangaId != null && chapterId != null) {
                return ReadingListChapterTarget(
                    listId = listId,
                    entryIndex = idx,
                    entry = candidate,
                    mangaId = mangaId,
                    chapterId = chapterId,
                )
            }
            idx += direction
        }
        return null
    }

    private class IndexedSeries(
        val index: Int,
        val series: LibrarySeriesRef,
    )

    private class IndexedChapter(
        val index: Int,
        val chapter: LibraryChapterRef,
    )

    private class MangaChapterIndex(
        private val chapters: List<LibraryChapterRef>,
    ) {
        private var numericBuckets: HashMap<Long, MutableList<IndexedChapter>>? = null
        private var overflowNumeric: MutableList<IndexedChapter>? = null
        private var exactNameMap: HashMap<String, IndexedChapter>? = null
        private var suffixTokenMap: HashMap<String, IndexedChapter>? = null
        private var trimmedLowerNames: Array<String>? = null

        fun findMatch(entry: CblEntry): LibraryChapterRef? {
            if (chapters.isEmpty()) return null
            val targetNumber = entry.parsedNumber
            if (targetNumber != null && targetNumber.isFinite()) {
                findByNumber(targetNumber)?.let { return it }
            }
            val normalizedNumber = entry.number.trim().lowercase(Locale.ROOT)
            if (normalizedNumber.isNotEmpty()) {
                return findByName(normalizedNumber)
            }
            return null
        }

        private fun findByNumber(targetNumber: Float): LibraryChapterRef? {
            if (numericBuckets == null) {
                buildNumericIndex()
            }
            val buckets = numericBuckets!!
            if (targetNumber > MAX_BUCKETABLE_CHAPTER_NUMBER || targetNumber < -NUMBER_EPSILON) {
                var best: IndexedChapter? = null
                overflowNumeric?.forEach { candidate ->
                    if (abs(candidate.chapter.chapterNumber - targetNumber) < NUMBER_EPSILON &&
                        (best == null || candidate.index < best!!.index)
                    ) {
                        best = candidate
                    }
                }
                return best?.chapter
            }
            val center = floor(targetNumber.toDouble() * CHAPTER_BUCKET_SCALE).toLong()
            var best: IndexedChapter? = null
            for (b in (center - 1L)..(center + 1L)) {
                val list = buckets[b] ?: continue
                for (candidate in list) {
                    if (best != null && candidate.index >= best!!.index) break
                    if (abs(candidate.chapter.chapterNumber - targetNumber) < NUMBER_EPSILON) {
                        best = candidate
                        break
                    }
                }
            }
            overflowNumeric?.forEach { candidate ->
                if ((best == null || candidate.index < best!!.index) &&
                    abs(candidate.chapter.chapterNumber - targetNumber) < NUMBER_EPSILON
                ) {
                    best = candidate
                }
            }
            return best?.chapter
        }

        private fun buildNumericIndex() {
            val buckets = HashMap<Long, MutableList<IndexedChapter>>(chapters.size)
            var overflow: MutableList<IndexedChapter>? = null
            for (i in chapters.indices) {
                val chapter = chapters[i]
                val num = chapter.chapterNumber
                if (num < 0f || !num.isFinite()) continue
                val indexed = IndexedChapter(i, chapter)
                if (num > MAX_BUCKETABLE_CHAPTER_NUMBER) {
                    if (overflow == null) overflow = ArrayList()
                    overflow.add(indexed)
                } else {
                    val bucket = floor(num.toDouble() * CHAPTER_BUCKET_SCALE).toLong()
                    buckets.getOrPut(bucket) { ArrayList(2) }.add(indexed)
                }
            }
            numericBuckets = buckets
            overflowNumeric = overflow
        }

        private fun findByName(normalizedNumber: String): LibraryChapterRef? {
            if (trimmedLowerNames == null) {
                buildNameIndex()
            }
            if (' ' in normalizedNumber) {
                val names = trimmedLowerNames!!
                val suffix = " $normalizedNumber"
                for (i in names.indices) {
                    val name = names[i]
                    if (name == normalizedNumber || name.endsWith(suffix)) {
                        return chapters[i]
                    }
                }
                return null
            }
            val exact = exactNameMap!![normalizedNumber]
            val suffixed = suffixTokenMap!![normalizedNumber]
            return when {
                exact == null -> suffixed?.chapter
                suffixed == null -> exact.chapter
                exact.index <= suffixed.index -> exact.chapter
                else -> suffixed.chapter
            }
        }

        private fun buildNameIndex() {
            val names = Array(chapters.size) { "" }
            val exact = HashMap<String, IndexedChapter>(chapters.size)
            val suffix = HashMap<String, IndexedChapter>(chapters.size)
            for (i in chapters.indices) {
                val trimmed = chapters[i].name.trim().lowercase(Locale.ROOT)
                names[i] = trimmed
                val indexed = IndexedChapter(i, chapters[i])
                exact.putIfAbsent(trimmed, indexed)
                val lastSpace = trimmed.lastIndexOf(' ')
                if (lastSpace >= 0 && lastSpace + 1 < trimmed.length) {
                    suffix.putIfAbsent(trimmed.substring(lastSpace + 1), indexed)
                }
            }
            trimmedLowerNames = names
            exactNameMap = exact
            suffixTokenMap = suffix
        }
    }

    private class RelinkIndex(
        seriesCatalog: List<LibrarySeriesRef>,
        chapters: List<LibraryChapterRef>,
    ) {
        private val byTracker = HashMap<String, HashMap<String, IndexedSeries>>()
        private val byNormalizedTitle = HashMap<String, LibrarySeriesRef>(seriesCatalog.size * 2)
        private val chaptersByManga = chapters.groupBy { it.mangaId }
        private val chapterIndices = HashMap<Long, MangaChapterIndex>()

        init {
            for (i in seriesCatalog.indices) {
                val series = seriesCatalog[i]
                if (series.trackerIds.isNotEmpty()) {
                    val indexed = IndexedSeries(i, series)
                    for ((source, value) in series.trackerIds) {
                        val normalizedSource = source.lowercase(Locale.ROOT)
                        byTracker
                            .getOrPut(normalizedSource) { HashMap() }
                            .putIfAbsent(value, indexed)
                    }
                }
                val normTitle = normalizeTitle(series.title)
                if (normTitle.isNotEmpty()) {
                    byNormalizedTitle.putIfAbsent(normTitle, series)
                }
                for (alt in series.altTitles) {
                    val normAlt = normalizeTitle(alt)
                    if (normAlt.isNotEmpty()) {
                        byNormalizedTitle.putIfAbsent(normAlt, series)
                    }
                }
            }
        }

        fun findMatchingSeries(entry: CblEntry): LibrarySeriesRef? {
            if (entry.databaseIds.isNotEmpty() && byTracker.isNotEmpty()) {
                var best: IndexedSeries? = null
                for ((key, value) in entry.databaseIds) {
                    byTracker[key]?.get(value)?.let { candidate ->
                        if (best == null || candidate.index < best!!.index) best = candidate
                    }
                    if (key.endsWith(SERIES_KEY_SUFFIX)) {
                        val baseKey = key.substring(0, key.length - SERIES_KEY_SUFFIX.length)
                        byTracker[baseKey]?.get(value)?.let { candidate ->
                            if (best == null || candidate.index < best!!.index) best = candidate
                        }
                    }
                }
                if (best != null) return best!!.series
            }

            val targetTitle = normalizeTitle(entry.series)
            if (targetTitle.isEmpty()) return null
            return byNormalizedTitle[targetTitle]
        }

        fun findMatchingChapter(
            mangaId: Long,
            entry: CblEntry,
        ): LibraryChapterRef? {
            val chapterList = chaptersByManga[mangaId] ?: return null
            if (chapterList.isEmpty()) return null
            val idx = chapterIndices.getOrPut(mangaId) { MangaChapterIndex(chapterList) }
            return idx.findMatch(entry)
        }
    }

    companion object {
        private const val KEY_READING_LISTS = "pref_cross_series_reading_lists"
        private const val NUMBER_EPSILON = 0.001f
        private const val CHAPTER_BUCKET_SCALE = 1_000.0
        private const val MAX_BUCKETABLE_CHAPTER_NUMBER = 1e12f
        private const val SERIES_KEY_SUFFIX = ":series"

        private val DEFAULT_JSON =
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }

        internal fun normalizeTitle(raw: String): String {
            val len = raw.length
            if (len == 0) return ""
            val sb = StringBuilder(len)
            var i = 0
            while (i < len) {
                val c = raw[i]
                if (c.code >= 128) {
                    return normalizeTitleUnicode(raw)
                }
                when {
                    c in 'a'..'z' || c in '0'..'9' -> sb.append(c)
                    c in 'A'..'Z' -> sb.append((c.code + 32).toChar())
                }
                i++
            }
            return sb.toString()
        }

        private fun normalizeTitleUnicode(raw: String): String {
            val lower = raw.lowercase(Locale.ROOT)
            val len = lower.length
            val sb = StringBuilder(len)
            var i = 0
            while (i < len) {
                val cp = Character.codePointAt(lower, i)
                if (Character.isLetter(cp) || Character.isDigit(cp)) {
                    sb.appendCodePoint(cp)
                }
                i += Character.charCount(cp)
            }
            return sb.toString()
        }
    }
}
