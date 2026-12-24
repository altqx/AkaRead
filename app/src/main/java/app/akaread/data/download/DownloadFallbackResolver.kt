package app.akaread.data.download

import app.akaread.data.database.models.Chapter
import app.akaread.data.merged.MergeSettings
import app.akaread.data.merged.MergedChapterEntry
import app.akaread.util.chapter.ScanlatorPriorityConfig
import app.akaread.util.chapter.ScanlatorPriorityEngine
import app.akaread.util.chapter.isAccessible
import kotlin.time.Clock
import kotlin.time.Instant

data class FallbackAttemptKey(
    val sourceId: Long,
    val chapterUrl: String,
)

data class DownloadFallbackCandidate<T : Chapter>(
    val sourceId: Long,
    val seriesUrl: String,
    val chapter: T,
    val sourcePriority: Int,
    val scanlatorPriority: Int,
) {
    val attemptKey: FallbackAttemptKey
        get() = FallbackAttemptKey(sourceId = sourceId, chapterUrl = chapter.url)
}

class DownloadFallbackResolver {
    /**
     * Resolves ranked fallback candidates for a failed [failedChapter] from alternate scanlators
     * on the same Series and/or linked merged Sources.
     *
     * Unrecognized chapter numbers (`chapter_number < 0f`) never resolve fallbacks.
     */
    fun <T : Chapter> resolveCandidates(
        failedChapter: Chapter,
        primarySourceId: Long,
        availableEntries: List<MergedChapterEntry<T>>,
        attemptedKeys: Set<FallbackAttemptKey> = emptySet(),
        mergeSettings: MergeSettings = MergeSettings(),
        scanlatorConfig: ScanlatorPriorityConfig = ScanlatorPriorityConfig(),
        now: Instant = Clock.System.now(),
    ): List<DownloadFallbackCandidate<T>> {
        if (!failedChapter.isRecognizedNumber) return emptyList()

        val failedKey = FallbackAttemptKey(primarySourceId, failedChapter.url)
        val blockedKeys = attemptedKeys + failedKey

        return availableEntries
            .asSequence()
            .withIndex()
            .filter { (_, entry) ->
                val candidateKey = FallbackAttemptKey(entry.sourceId, entry.chapter.url)
                if (candidateKey in blockedKeys) return@filter false
                if (!entry.chapter.isRecognizedNumber) return@filter false
                if (entry.chapter.chapter_number != failedChapter.chapter_number) return@filter false
                if (!mergeSettings.downloadFallbackEnabled && entry.sourceId != primarySourceId) {
                    return@filter false
                }
                if (!entry.chapter.isAccessible(now)) return@filter false
                ScanlatorPriorityEngine.isIncluded(entry.chapter.scanlator, scanlatorConfig)
            }.map { (index, entry) ->
                val resolvedSourcePriority =
                    mergeSettings.priorityIndexOf(entry.sourceId, entry.sourcePriorityIndex)
                val resolvedScanlatorPriority =
                    ScanlatorPriorityEngine.priorityFor(entry.chapter.scanlator, scanlatorConfig)
                index to
                    DownloadFallbackCandidate(
                        sourceId = entry.sourceId,
                        seriesUrl = entry.seriesUrl,
                        chapter = entry.chapter,
                        sourcePriority = resolvedSourcePriority,
                        scanlatorPriority = resolvedScanlatorPriority,
                    )
            }.sortedWith(
                compareBy<Pair<Int, DownloadFallbackCandidate<T>>>(
                    { it.second.sourcePriority },
                    { it.second.scanlatorPriority },
                    { it.first },
                ),
            ).map { it.second }
            .toList()
    }

    fun <T : Chapter> resolveNextCandidate(
        failedChapter: Chapter,
        primarySourceId: Long,
        availableEntries: List<MergedChapterEntry<T>>,
        attemptedKeys: Set<FallbackAttemptKey> = emptySet(),
        mergeSettings: MergeSettings = MergeSettings(),
        scanlatorConfig: ScanlatorPriorityConfig = ScanlatorPriorityConfig(),
        now: Instant = Clock.System.now(),
    ): DownloadFallbackCandidate<T>? =
        resolveCandidates(
            failedChapter = failedChapter,
            primarySourceId = primarySourceId,
            availableEntries = availableEntries,
            attemptedKeys = attemptedKeys,
            mergeSettings = mergeSettings,
            scanlatorConfig = scanlatorConfig,
            now = now,
        ).firstOrNull()
}
