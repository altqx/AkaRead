package app.akaread.data.merged

import app.akaread.data.database.models.Chapter
import app.akaread.util.chapter.ScanlatorPriorityConfig
import app.akaread.util.chapter.ScanlatorPriorityEngine

data class MergedChapterEntry<T : Chapter>(
    val chapter: T,
    val sourceId: Long,
    val seriesUrl: String,
    val sourcePriorityIndex: Int = Int.MAX_VALUE,
)

object MergedChapterMerger {
    /**
     * Merges chapters across linked Sources honoring [MergeSettings.sourcePriorityOrder].
     * Recognized chapter numbers (`chapter_number >= 0f`) are deduplicated according to
     * [MergeSettings.dedupeMode]; unrecognized chapter numbers (`chapter_number < 0f`) are
     * never deduplicated against each other.
     */
    fun <T : Chapter> merge(
        chaptersBySource: List<MergedChapterEntry<T>>,
        settings: MergeSettings = MergeSettings(),
        scanlatorConfig: ScanlatorPriorityConfig = ScanlatorPriorityConfig(),
    ): List<MergedChapterEntry<T>> {
        if (chaptersBySource.isEmpty()) return emptyList()

        val filtered =
            chaptersBySource
                .filter { entry ->
                    ScanlatorPriorityEngine.isIncluded(entry.chapter.scanlator, scanlatorConfig)
                }.mapIndexed { index, entry ->
                    val resolvedPriority =
                        settings.priorityIndexOf(entry.sourceId, entry.sourcePriorityIndex)
                    IndexedEntry(
                        entry = entry.copy(sourcePriorityIndex = resolvedPriority),
                        originalIndex = index,
                        scanlatorPriority =
                            ScanlatorPriorityEngine.priorityFor(entry.chapter.scanlator, scanlatorConfig),
                    )
                }

        if (filtered.isEmpty()) return emptyList()

        val selected =
            when (settings.dedupeMode) {
                MergedDedupeMode.NONE -> filtered
                MergedDedupeMode.PRIORITY ->
                    dedupeRecognized(filtered) { a, b ->
                        compareBySourceThenScanlator(a, b)
                    }
                MergedDedupeMode.SCANLATOR_PRIORITY ->
                    dedupeRecognized(filtered) { a, b ->
                        compareByScanlatorThenSource(a, b)
                    }
            }

        return selected
            .sortedWith(
                compareBy<IndexedEntry<T>>(
                    { if (it.entry.chapter.isRecognizedNumber) 0 else 1 },
                    { if (it.entry.chapter.isRecognizedNumber) -it.entry.chapter.chapter_number else 0f },
                    { it.entry.sourcePriorityIndex },
                    { it.scanlatorPriority },
                    { it.originalIndex },
                ),
            ).map { it.entry }
    }

    fun <T : Chapter> mergeBySourceMap(
        chaptersBySource: Map<Long, List<T>>,
        seriesUrlBySource: Map<Long, String> = emptyMap(),
        settings: MergeSettings = MergeSettings(),
        scanlatorConfig: ScanlatorPriorityConfig = ScanlatorPriorityConfig(),
    ): List<MergedChapterEntry<T>> {
        val entries = mutableListOf<MergedChapterEntry<T>>()
        var fallbackSourceOrder = 0
        chaptersBySource.forEach { (sourceId, chapters) ->
            val fallbackIndex = settings.sourcePriorityOrder.size + fallbackSourceOrder++
            val seriesUrl = seriesUrlBySource[sourceId].orEmpty()
            chapters.forEach { chapter ->
                entries +=
                    MergedChapterEntry(
                        chapter = chapter,
                        sourceId = sourceId,
                        seriesUrl = seriesUrl,
                        sourcePriorityIndex = settings.priorityIndexOf(sourceId, fallbackIndex),
                    )
            }
        }
        return merge(entries, settings, scanlatorConfig)
    }

    private fun <T : Chapter> dedupeRecognized(
        entries: List<IndexedEntry<T>>,
        comparator: Comparator<IndexedEntry<T>>,
    ): List<IndexedEntry<T>> {
        val bestRecognized = LinkedHashMap<Float, IndexedEntry<T>>()
        val unrecognized = mutableListOf<IndexedEntry<T>>()

        entries.forEach { candidate ->
            if (!candidate.entry.chapter.isRecognizedNumber) {
                unrecognized += candidate
                return@forEach
            }
            val chapterNumber = candidate.entry.chapter.chapter_number
            val currentBest = bestRecognized[chapterNumber]
            if (currentBest == null || comparator.compare(candidate, currentBest) < 0) {
                bestRecognized[chapterNumber] = candidate
            }
        }

        return bestRecognized.values + unrecognized
    }

    private fun <T : Chapter> compareBySourceThenScanlator(
        a: IndexedEntry<T>,
        b: IndexedEntry<T>,
    ): Int {
        val sourceCmp = a.entry.sourcePriorityIndex.compareTo(b.entry.sourcePriorityIndex)
        if (sourceCmp != 0) return sourceCmp
        val scanlatorCmp = a.scanlatorPriority.compareTo(b.scanlatorPriority)
        if (scanlatorCmp != 0) return scanlatorCmp
        return a.originalIndex.compareTo(b.originalIndex)
    }

    private fun <T : Chapter> compareByScanlatorThenSource(
        a: IndexedEntry<T>,
        b: IndexedEntry<T>,
    ): Int {
        val scanlatorCmp = a.scanlatorPriority.compareTo(b.scanlatorPriority)
        if (scanlatorCmp != 0) return scanlatorCmp
        val sourceCmp = a.entry.sourcePriorityIndex.compareTo(b.entry.sourcePriorityIndex)
        if (sourceCmp != 0) return sourceCmp
        return a.originalIndex.compareTo(b.originalIndex)
    }

    private data class IndexedEntry<T : Chapter>(
        val entry: MergedChapterEntry<T>,
        val originalIndex: Int,
        val scanlatorPriority: Int,
    )
}
