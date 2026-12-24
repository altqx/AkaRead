package app.akaread.util.chapter

import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.Manga
import app.akaread.data.download.DownloadManager
import app.akaread.data.preference.PreferencesHelper
import app.akaread.di.AppGraph
import kotlin.time.Clock
import kotlin.time.Instant

class ChapterFilter(
    val preferences: PreferencesHelper = AppGraph.get().preferencesHelper,
    val downloadManager: DownloadManager = AppGraph.get().downloadManager,
    val scanlatorPriorityStore: ScanlatorPriorityStore = AppGraph.get().scanlatorPriorityStore,
) {
    private fun scanlatorConfigFor(manga: Manga): ScanlatorPriorityConfig =
        scanlatorPriorityStore.getConfig(
            seriesKey = ScanlatorPriorityStore.seriesKey(manga.source, manga.url),
            fallbackGlobalExcludeBlank = preferences.excludeBlankScanlators().get(),
        )

    fun <T : Chapter> filterChapters(
        chapters: List<T>,
        manga: Manga,
        allowedLanguages: Set<String> = emptySet(),
    ): List<T> =
        filterChaptersByFlags(
            chapters = chapters,
            manga = manga,
            readFilter = manga.readFilter(preferences),
            downloadedFilter = manga.downloadedFilter(preferences),
            bookmarkedFilter = manga.bookmarkedFilter(preferences),
            accessFilter = manga.accessFilter(preferences),
            allowedLanguages = allowedLanguages,
            scanlatorPriorityConfig = scanlatorConfigFor(manga),
            isDownloaded = { chapter -> downloadManager.isChapterDownloaded(chapter, manga) },
        )

    fun <T : Chapter> filterChaptersForReader(
        chapters: List<T>,
        manga: Manga,
        selectedChapter: T? = null,
    ): List<T> =
        filterChaptersForReaderInternal(
            chapters = chapters,
            manga = manga,
            selectedChapter = selectedChapter,
            skipRead = preferences.skipRead(),
            skipFiltered = preferences.skipFiltered(),
            skipDupe = preferences.skipDupe().get(),
            scanlatorPriorityConfig = scanlatorConfigFor(manga),
            applyChapterFilters = { list -> filterChapters(list, manga) },
        )

    companion object {
        fun <T : Chapter> List<T>.filterChaptersByScanlators(manga: Manga): List<T> {
            val excludedScanlators = ChapterUtil.getExcludedScanlators(manga.filtered_scanlators)
            if (excludedScanlators.isEmpty()) return this
            return filterNot { ChapterUtil.isChapterExcluded(it.scanlator, excludedScanlators) }
        }

        fun <T : Chapter> List<T>.filterChaptersByLanguage(
            language: String?,
            includeUnspecified: Boolean = true,
        ): List<T> {
            val normalized = normalizeLanguageTag(language) ?: return this
            return filterChaptersByLanguages(setOf(normalized), includeUnspecified)
        }

        fun <T : Chapter> List<T>.filterChaptersByLanguages(
            allowedLanguages: Set<String>,
            includeUnspecified: Boolean = true,
        ): List<T> {
            val normalizedAllowed = allowedLanguages.mapNotNullTo(HashSet(), ::normalizeLanguageTag)
            if (normalizedAllowed.isEmpty()) return this
            return filter { chapter ->
                val chapterLang = normalizeLanguageTag(chapter.language)
                if (chapterLang == null) {
                    includeUnspecified
                } else {
                    chapterLang in normalizedAllowed ||
                        normalizedAllowed.any { allowed -> chapterLang.startsWith("$allowed-") }
                }
            }
        }

        fun availableLanguages(chapters: List<Chapter>): List<String> =
            chapters
                .asSequence()
                .mapNotNull { it.language?.trim()?.takeIf(String::isNotEmpty) }
                .distinctBy { normalizeLanguageTag(it) }
                .sortedBy { normalizeLanguageTag(it) }
                .toList()

        private fun normalizeLanguageTag(tag: String?): String? =
            tag?.trim()?.takeIf(String::isNotEmpty)?.replace('_', '-')?.lowercase()
    }
}

internal fun <T : Chapter> filterChaptersByFlags(
    chapters: List<T>,
    manga: Manga,
    readFilter: Int = manga.readFilter,
    downloadedFilter: Int = manga.downloadedFilter,
    bookmarkedFilter: Int = manga.bookmarkedFilter,
    accessFilter: Int = manga.accessFilter,
    allowedLanguages: Set<String> = emptySet(),
    scanlatorPriorityConfig: ScanlatorPriorityConfig = ScanlatorPriorityConfig(),
    isDownloaded: (T) -> Boolean = { false },
    now: Instant = Clock.System.now(),
): List<T> {
    val readEnabled = readFilter == Manga.CHAPTER_SHOW_READ
    val unreadEnabled = readFilter == Manga.CHAPTER_SHOW_UNREAD
    val downloadEnabled = downloadedFilter == Manga.CHAPTER_SHOW_DOWNLOADED
    val notDownloadEnabled = downloadedFilter == Manga.CHAPTER_SHOW_NOT_DOWNLOADED
    val bookmarkEnabled = bookmarkedFilter == Manga.CHAPTER_SHOW_BOOKMARKED
    val notBookmarkEnabled = bookmarkedFilter == Manga.CHAPTER_SHOW_NOT_BOOKMARKED
    val lockedEnabled = accessFilter == Manga.CHAPTER_SHOW_LOCKED
    val accessibleEnabled = accessFilter == Manga.CHAPTER_SHOW_ACCESSIBLE

    val filteredChapters =
        with(ChapterFilter) {
            chapters
                .filterChaptersByScanlators(manga)
                .filterChaptersByLanguages(allowedLanguages)
        }.let { ScanlatorPriorityEngine.filterByScanlatorPriority(it, scanlatorPriorityConfig) }
    return if (
        readEnabled ||
        unreadEnabled ||
        downloadEnabled ||
        notDownloadEnabled ||
        bookmarkEnabled ||
        notBookmarkEnabled ||
        lockedEnabled ||
        accessibleEnabled
    ) {
        filteredChapters.filter {
            if (
                (readEnabled && it.read.not()) ||
                (unreadEnabled && it.read) ||
                (bookmarkEnabled && it.bookmark.not()) ||
                (notBookmarkEnabled && it.bookmark) ||
                (downloadEnabled && isDownloaded(it).not()) ||
                (notDownloadEnabled && isDownloaded(it)) ||
                (lockedEnabled && it.isRestricted(now).not()) ||
                (accessibleEnabled && it.isAccessible(now).not())
            ) {
                return@filter false
            }
            return@filter true
        }
    } else {
        filteredChapters
    }
}

internal fun <T : Chapter> filterChaptersForReaderInternal(
    chapters: List<T>,
    manga: Manga,
    selectedChapter: T? = null,
    skipRead: Boolean = false,
    skipFiltered: Boolean = false,
    skipDupe: Boolean = false,
    scanlatorPriorityConfig: ScanlatorPriorityConfig = ScanlatorPriorityConfig(),
    applyChapterFilters: (List<T>) -> List<T> = { it },
    now: Instant = Clock.System.now(),
): List<T> {
    var filteredChapters =
        with(ChapterFilter) { chapters.filterChaptersByScanlators(manga) }
            .let { ScanlatorPriorityEngine.filterByScanlatorPriority(it, scanlatorPriorityConfig) }
            .filterNot { it.isRestricted(now) }

    if (skipRead) {
        filteredChapters = filteredChapters.filter { !it.read }
    }
    if (skipFiltered) {
        filteredChapters = applyChapterFilters(filteredChapters)
    }
    if (skipDupe) {
        val deduped = mutableListOf<T>()
        val recognizedGroups = LinkedHashMap<Float, MutableList<T>>()
        val resultOrder = mutableListOf<Any>()

        filteredChapters.forEach { chapter ->
            if (!chapter.isRecognizedNumber) {
                resultOrder += chapter
            } else {
                val group = recognizedGroups[chapter.chapter_number]
                if (group == null) {
                    recognizedGroups[chapter.chapter_number] = mutableListOf(chapter)
                    resultOrder += chapter.chapter_number
                } else {
                    group += chapter
                }
            }
        }

        resultOrder.forEach { item ->
            @Suppress("UNCHECKED_CAST")
            if (item is Float) {
                val grouped = recognizedGroups.getValue(item)
                val chosen =
                    grouped.find { it.id == selectedChapter?.id }
                        ?: grouped.find { it.scanlator == selectedChapter?.scanlator }
                        ?: grouped.find {
                            val mainScans = ChapterUtil.getScanlators(it.scanlator)
                            val currScans = ChapterUtil.getScanlators(selectedChapter?.scanlator)
                            mainScans.isNotEmpty() && currScans.isNotEmpty() && mainScans.any { scanlator -> currScans.contains(scanlator) }
                        }
                        ?: grouped.minByOrNull {
                            ScanlatorPriorityEngine.priorityFor(it.scanlator, scanlatorPriorityConfig)
                        }
                        ?: grouped.first()
                deduped += chosen
            } else {
                deduped += item as T
            }
        }
        filteredChapters = deduped
    }

    if (selectedChapter != null) {
        val alreadyPresent =
            if (selectedChapter.id != null) {
                filteredChapters.any { it.id == selectedChapter.id }
            } else {
                filteredChapters.any { it === selectedChapter }
            }
        if (!alreadyPresent) {
            filteredChapters = filteredChapters + selectedChapter
        }
    }

    return filteredChapters
}
