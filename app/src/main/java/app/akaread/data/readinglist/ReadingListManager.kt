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
        val chaptersByManga = chapters.groupBy { it.mangaId }
        var newlyLinked = 0

        val updatedEntries =
            list.entries.map { entry ->
                if (!entry.isGhost) return@map entry
                val matchedSeries = findMatchingSeries(entry, seriesCatalog) ?: return@map entry
                val matchedChapter =
                    findMatchingChapter(entry, chaptersByManga[matchedSeries.mangaId].orEmpty())
                        ?: return@map entry
                newlyLinked++
                entry.copy(
                    linkedMangaId = matchedSeries.mangaId,
                    linkedChapterId = matchedChapter.chapterId,
                )
            }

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
    ): List<RelinkResult> =
        getLists().mapNotNull { list ->
            relinkGhosts(list.id, seriesCatalog, chapters)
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

    private fun findMatchingSeries(
        entry: CblEntry,
        catalog: List<LibrarySeriesRef>,
    ): LibrarySeriesRef? {
        if (entry.databaseIds.isNotEmpty()) {
            val byId =
                catalog.firstOrNull { series ->
                    series.trackerIds.any { (source, value) ->
                        val normalizedSource = source.lowercase(Locale.ROOT)
                        entry.databaseIds[normalizedSource] == value ||
                            entry.databaseIds["$normalizedSource:series"] == value
                    }
                }
            if (byId != null) return byId
        }

        val targetTitle = normalizeTitle(entry.series)
        if (targetTitle.isEmpty()) return null
        return catalog.firstOrNull { series ->
            normalizeTitle(series.title) == targetTitle ||
                series.altTitles.any { normalizeTitle(it) == targetTitle }
        }
    }

    private fun findMatchingChapter(
        entry: CblEntry,
        chapters: List<LibraryChapterRef>,
    ): LibraryChapterRef? {
        val targetNumber = entry.parsedNumber
        if (targetNumber != null) {
            chapters
                .firstOrNull { it.chapterNumber >= 0f && abs(it.chapterNumber - targetNumber) < NUMBER_EPSILON }
                ?.let { return it }
        }
        val normalizedNumber = entry.number.trim().lowercase(Locale.ROOT)
        if (normalizedNumber.isNotEmpty()) {
            return chapters.firstOrNull { chapter ->
                chapter.name.trim().lowercase(Locale.ROOT) == normalizedNumber ||
                    chapter.name.trim().lowercase(Locale.ROOT).endsWith(" $normalizedNumber")
            }
        }
        return null
    }

    companion object {
        private const val KEY_READING_LISTS = "pref_cross_series_reading_lists"
        private const val NUMBER_EPSILON = 0.001f

        private val DEFAULT_JSON =
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }

        internal fun normalizeTitle(raw: String): String =
            raw
                .lowercase(Locale.ROOT)
                .replace(Regex("[^a-z0-9\\p{L}\\p{Nd}]"), "")
    }
}
