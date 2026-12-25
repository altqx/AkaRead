package app.akaread.util.chapter

import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.Manga
import app.akaread.data.preference.PreferencesHelper
import app.akaread.di.AppGraph
import app.akaread.util.chapter.ChapterFilter.Companion.filterChaptersByScanlators
import app.akaread.util.lang.compareToCaseInsensitiveNaturalOrder
import kotlin.time.Clock
import kotlin.time.Instant

class ChapterSort(
    val manga: Manga,
    val chapterFilter: ChapterFilter = AppGraph.get().chapterFilter,
    val preferences: PreferencesHelper = AppGraph.get().preferencesHelper,
) {
    fun <T : Chapter> getChaptersSorted(
        rawChapters: List<T>,
        andFiltered: Boolean = true,
        filterForReader: Boolean = false,
        currentChapter: T? = null,
    ): List<T> {
        val chapters =
            when {
                filterForReader ->
                    chapterFilter.filterChaptersForReader(
                        rawChapters,
                        manga,
                        currentChapter,
                    )
                andFiltered -> chapterFilter.filterChapters(rawChapters, manga)
                else -> rawChapters
            }

        return chapters.sortedWith(sortComparator())
    }

    fun <T : Chapter> getNextUnreadChapter(
        rawChapters: List<T>,
        andFiltered: Boolean = true,
    ): T? {
        val chapters =
            when {
                andFiltered -> chapterFilter.filterChapters(rawChapters, manga)
                else -> rawChapters.filterChaptersByScanlators(manga)
            }

        return findNextUnreadChapter(chapters, sortComparator(true))
    }

    fun <T : Chapter> sortComparator(ignoreAsc: Boolean = false): Comparator<T> =
        sortComparator(
            sorting = manga.chapterOrder(preferences),
            sortDescending = !ignoreAsc && manga.sortDescending(preferences),
        )

    companion object {
        fun <T : Chapter> sortComparator(
            sorting: Int,
            sortDescending: Boolean,
        ): Comparator<T> {
            val sortFunction: (T, T) -> Int =
                when (sorting) {
                    Manga.CHAPTER_SORTING_SOURCE ->
                        when (sortDescending) {
                            true -> { c1, c2 -> c1.source_order.compareTo(c2.source_order) }
                            false -> { c1, c2 -> c2.source_order.compareTo(c1.source_order) }
                        }
                    Manga.CHAPTER_SORTING_NUMBER ->
                        when (sortDescending) {
                            true -> { c1, c2 -> compareChapterNumbersNatural(c2.chapter_number, c1.chapter_number) }
                            false -> { c1, c2 -> compareChapterNumbersNatural(c1.chapter_number, c2.chapter_number) }
                        }
                    Manga.CHAPTER_SORTING_UPLOAD_DATE ->
                        when (sortDescending) {
                            true -> { c1, c2 -> c2.date_upload.compareTo(c1.date_upload) }
                            false -> { c1, c2 -> c1.date_upload.compareTo(c2.date_upload) }
                        }
                    Manga.CHAPTER_SORTING_ALPHABET ->
                        when (sortDescending) {
                            true -> { c1, c2 -> c2.name.compareToCaseInsensitiveNaturalOrder(c1.name) }
                            false -> { c1, c2 -> c1.name.compareToCaseInsensitiveNaturalOrder(c2.name) }
                        }
                    else -> { c1, c2 -> c1.source_order.compareTo(c2.source_order) }
                }
            return Comparator(sortFunction)
        }
    }
}

internal fun <T : Chapter> findNextUnreadChapter(
    chapters: List<T>,
    comparator: Comparator<T>,
    now: Instant = Clock.System.now(),
): T? {
    var best: T? = null
    for (i in chapters.indices) {
        val chapter = chapters[i]
        if (chapter.read || chapter.isRestricted(now)) continue
        val currentBest = best
        if (currentBest == null || comparator.compare(chapter, currentBest) < 0) {
            best = chapter
        }
    }
    return best
}

internal fun compareChapterNumbersNatural(
    a: Float,
    b: Float,
): Int {
    if (a.toRawBits() == b.toRawBits()) return 0
    // Float.toString emits plain decimal "<int>.<frac>" without scientific notation for +0.0 and [1e-3, 1e7).
    val aFast = a.toRawBits() == 0 || (a >= 0.001f && a < 10_000_000f)
    val bFast = b.toRawBits() == 0 || (b >= 0.001f && b < 10_000_000f)
    if (aFast && bFast) {
        val aInt = a.toInt()
        val bInt = b.toInt()
        if (aInt != bInt) return aInt.compareTo(bInt)
        if (a == aInt.toFloat() && b == bInt.toFloat()) return 0
    }
    return a.toString().compareToCaseInsensitiveNaturalOrder(b.toString())
}
