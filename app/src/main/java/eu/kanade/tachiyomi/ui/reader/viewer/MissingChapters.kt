package eu.kanade.tachiyomi.ui.reader.viewer

import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import kotlin.math.floor

private val pattern = Regex("""\d+""")

private val firstNumber = Regex("""^\s*#(\d+)(?:\.\d+)?""")
private val nextNumber = Regex("""\s*([,-])\s*#?(\d+)(?:\.\d+)?""")

// Keep merged entries such as #001-#003,#005 as intervals. A filename can contain
// a very large number, so never allocate a collection proportional to the gap.
private fun coveredChapters(name: String): List<IntRange> {
    val first = firstNumber.find(name) ?: return emptyList()
    var previous = first.groupValues[1].toIntOrNull() ?: return emptyList()
    var offset = first.range.last + 1
    val ranges = mutableListOf<IntRange>()
    while (offset < name.length) {
        val match = nextNumber.matchAt(name, offset) ?: break
        val number = match.groupValues[2].toIntOrNull() ?: break
        if (ranges.isEmpty()) ranges += previous..previous
        ranges +=
            if (match.groupValues[1] == "-") {
                minOf(previous, number)..maxOf(previous, number)
            } else {
                number..number
            }
        previous = number
        offset = match.range.last + 1
    }
    return ranges
}

fun hasMissingChapters(
    higherReaderChapter: ReaderChapter?,
    lowerReaderChapter: ReaderChapter?,
): Boolean {
    if (higherReaderChapter == null || lowerReaderChapter == null) return false
    return hasMissingChapters(higherReaderChapter.chapter, lowerReaderChapter.chapter)
}

fun hasMissingChapters(
    higherChapter: Chapter?,
    lowerChapter: Chapter?,
): Boolean {
    if (higherChapter == null || lowerChapter == null) return false
    // Check if name contains a number that is potential chapter number
    if (!pattern.containsMatchIn(higherChapter.name) || !pattern.containsMatchIn(lowerChapter.name)) return false
    // Check if potential chapter number was recognized as chapter number
    if (!higherChapter.isRecognizedNumber || !lowerChapter.isRecognizedNumber) return false
    return calculateChapterDifference(higherChapter, lowerChapter) > 0f
}

fun hasMissingChapters(
    higherChapterNumber: Float,
    lowerChapterNumber: Float,
): Boolean {
    if (higherChapterNumber < 0f || lowerChapterNumber < 0f) return false
    return calculateChapterDifference(higherChapterNumber, lowerChapterNumber) > 0f
}

fun calculateChapterDifference(
    higherReaderChapter: ReaderChapter?,
    lowerReaderChapter: ReaderChapter?,
): Float {
    if (higherReaderChapter == null || lowerReaderChapter == null) return 0f
    return calculateChapterDifference(higherReaderChapter.chapter, lowerReaderChapter.chapter)
}

fun calculateChapterDifference(
    higherChapter: Chapter?,
    lowerChapter: Chapter?,
): Float {
    if (higherChapter == null || lowerChapter == null) return 0f
    // Check if name contains a number that is potential chapter number
    if (!pattern.containsMatchIn(higherChapter.name) || !pattern.containsMatchIn(lowerChapter.name)) return 0f
    // Check if potential chapter number was recognized as chapter number
    if (!higherChapter.isRecognizedNumber || !lowerChapter.isRecognizedNumber) return 0f
    val rawDifference = calculateChapterDifference(higherChapter.chapter_number, lowerChapter.chapter_number)
    if (rawDifference <= 0f) return rawDifference

    // Only parse merged chapter-number lists/ranges once a gap is actually found, since that's rare.
    val covered = coveredChapters(lowerChapter.name) + coveredChapters(higherChapter.name)
    if (covered.isEmpty()) return rawDifference

    var cursor = lowerChapter.chapter_number.toInt().toLong() + 1
    val endExclusive = higherChapter.chapter_number.toInt().toLong()
    var missing = 0L
    for (range in covered.sortedBy { it.first }) {
        if (cursor >= endExclusive || range.first >= endExclusive) break
        if (range.first > cursor) missing += range.first - cursor
        cursor = maxOf(cursor, range.last.toLong() + 1)
    }
    return (missing + (endExclusive - cursor).coerceAtLeast(0)).toFloat()
}

fun calculateChapterDifference(
    higherChapterNumber: Float,
    lowerChapterNumber: Float,
): Float {
    if (higherChapterNumber < 0f || lowerChapterNumber < 0f) return 0f
    return floor(higherChapterNumber) - floor(lowerChapterNumber) - 1f
}

internal data class ChapterGap(
    val position: Int,
    val count: Int,
    val start: Int,
    val end: Int,
)

// Both the header and the dividers use these positions in the displayed chapter order.
// A filtered list intentionally omits releases and cannot establish which ones are missing.
internal fun chapterGaps(
    chapters: List<Chapter>,
    totalChapters: Int,
    descending: Boolean,
): List<ChapterGap> {
    if (chapters.size < 2 || chapters.size != totalChapters) return emptyList()

    val gaps = mutableListOf<ChapterGap>()
    var anchor = chapters.first()
    for (i in 1 until chapters.size) {
        val current = chapters[i]
        val next = chapters.getOrNull(i + 1)
        if (next != null && isChapterNumberOutlier(anchor, current, next)) continue

        val higher = if (descending) anchor else current
        val lower = if (descending) current else anchor
        val count = calculateChapterDifference(higher, lower).toInt()
        if (count > 0) {
            gaps += ChapterGap(i, count, lower.chapter_number.toInt() + 1, higher.chapter_number.toInt() - 1)
        }
        anchor = current
    }

    val oldest = if (descending) anchor else chapters.first()
    if (oldest.chapter_number >= 2f && pattern.containsMatchIn(oldest.name)) {
        val count = oldest.chapter_number.toInt() - 1
        val position = if (descending) chapters.size else 0
        gaps += ChapterGap(position, count, 1, count)
    }
    return gaps
}

/**
 * True if [candidateChapter] looks like a mis-numbered bonus/extra chapter rather than a genuine
 * gap in the main numbering: [prevChapter] and [nextChapter] are themselves (near-)consecutive,
 * but [candidateChapter] sits far outside that pair's number range. Sources label these chapters
 * inconsistently (e.g. "ex - Bonus Chapter 38" between chapters 174 and 175), so this only catches
 * a single stray chapter wedged between two chapters that are truly adjacent to each other.
 */
fun isChapterNumberOutlier(
    prevChapter: Chapter,
    candidateChapter: Chapter,
    nextChapter: Chapter,
): Boolean {
    if (!prevChapter.isRecognizedNumber || !candidateChapter.isRecognizedNumber || !nextChapter.isRecognizedNumber) {
        return false
    }
    val outerHigher = maxOf(prevChapter.chapter_number, nextChapter.chapter_number)
    val outerLower = minOf(prevChapter.chapter_number, nextChapter.chapter_number)
    // prevChapter and nextChapter must themselves be (near-)consecutive for candidateChapter to be
    // considered a stray outlier rather than part of a genuinely large gap.
    if (floor(outerHigher) - floor(outerLower) > 1f) return false
    return candidateChapter.chapter_number < outerLower - 1f || candidateChapter.chapter_number > outerHigher + 1f
}
