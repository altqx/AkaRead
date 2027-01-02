package app.akaread.ui.source.globalsearch

import app.akaread.data.database.models.Chapter

internal data class GlobalSearchChapterSummary(
    val chapterCount: Int,
    val latestChapter: Float,
)

internal fun summarizeGlobalSearchChapters(chapters: List<Chapter>): GlobalSearchChapterSummary {
    if (chapters.isEmpty()) return GlobalSearchChapterSummary(chapterCount = 0, latestChapter = -1f)
    return GlobalSearchChapterSummary(
        chapterCount = chapters.size,
        latestChapter = chapters.maxOfOrNull { it.chapter_number } ?: -1f,
    )
}

internal class GlobalSearchChapterSummaryCache(
    private val maxEntries: Int = 512,
) {
    private val map =
        object : LinkedHashMap<Long, GlobalSearchChapterSummary>(maxEntries, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, GlobalSearchChapterSummary>?): Boolean =
                size > maxEntries
        }

    @Synchronized
    operator fun get(mangaId: Long): GlobalSearchChapterSummary? = map[mangaId]

    @Synchronized
    operator fun set(
        mangaId: Long,
        summary: GlobalSearchChapterSummary,
    ) {
        map[mangaId] = summary
    }

    @Synchronized
    fun clear() {
        map.clear()
    }
}
