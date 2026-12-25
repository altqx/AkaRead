package app.akaread.util.chapter

import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.floor
import kotlin.math.round

object ChapterRecognition {
    private const val NUMBER_PATTERN = """([0-9]+)(\.[0-9]+)?(\.?[a-z]+)?"""

    private val basic = Regex("""(?<=ch\.) *$NUMBER_PATTERN""")
    private val number = Regex(NUMBER_PATTERN)
    private val unwanted = Regex("""\b(?:ver|version)[^a-z]?[0-9]+""")
    private val unwantedWhiteSpace = Regex("""\s(?=extra|special|omake)""")
    private val volume =
        Regex("""\b(?:(?:vol(?:ume)?|season)[^a-z0-9]? *|[vs]\.?)([0-9]+(?:\.[0-9]+)?)(?=\b|c(?:h(?:ap(?:ter)?)?)?\.?[0-9])""")
    private val part = Regex("""\bpart\.? *([0-9]+|i{1,3}|iv|vi{0,3}|ix|x)\b""")
    private val romanNumerals = listOf("i", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x")
    private val anyNumber = Regex("""[0-9]+(?:\.[0-9]+)?""")
    private val chapterPrefix = Regex("""(?:\b(?:ch|chap|chapter|ep|episode)\.? *|#)$""")
    private val bonus = Regex("""\b(?:extra|bonus|omake|special|side ?story|afterword|interlude)""")
    private val prologue = Regex("""\b(?:prologue|one.?shot|pilot)\b""")

    /** Recognized volume and chapter strings (e.g. "10.5", "19a"), or `null` when unrecognized. */
    data class ChapterNumbering(
        val volume: String?,
        val chapter: String?,
    )

    private data class RecognizedNumber(
        val value: Double,
        val letter: Char? = null,
    ) {
        override fun toString(): String = formatNumber(value) + (letter?.toString() ?: "")
    }

    /** Recognizes and mutates [chapter]'s number in place when its source number is unknown. */
    fun parseChapterNumber(
        chapter: SChapter,
        manga: SManga,
    ) {
        parseChapterNumbers(manga, listOf(chapter))
    }

    /**
     * Recognizes and assigns chapter numbers for [chapters] (ordered most to least recent),
     * preserving numbers the source already provided.
     */
    fun parseChapterNumbers(
        manga: SManga,
        chapters: List<SChapter>,
    ) {
        if (chapters.isEmpty() || chapters.all { it.chapter_number.isKnown() }) return
        val lowerTitle = manga.originalTitle.lowercase()
        val parseIndices = ArrayList<Int>()
        for (i in chapters.indices) {
            val chNum = chapters[i].chapter_number
            if (!chNum.isFinite() || !chNum.isKnown()) {
                parseIndices.add(i)
            }
        }
        val names = arrayOfNulls<String>(chapters.size)
        for (i in parseIndices) {
            names[i] = cleanName(lowerTitle, chapters[i].name)
        }
        val sharedNumbers = findSharedNumbersForUnknown(names, chapters, parseIndices)
        val chapterNumbers = arrayOfNulls<RecognizedNumber>(chapters.size)
        var hasUnresolved = false
        for (i in parseIndices) {
            val cleaned = names[i]!!
            val ranges = sharedNumbers?.get(i)
            val parsed = parseName(if (ranges != null) cleaned.removeRanges(ranges) else cleaned)
            chapterNumbers[i] = parsed
            if (parsed == null) {
                hasUnresolved = true
            }
        }

        if (hasUnresolved) {
            val volumes = arrayOfNulls<Double>(chapters.size)
            val volumeComputed = BooleanArray(chapters.size)
            fun ensureVolume(index: Int) {
                if (volumeComputed[index]) return
                volumeComputed[index] = true
                val cleaned = names[index] ?: cleanName(lowerTitle, chapters[index].name).also { names[index] = it }
                volumes[index] = extractVolume(cleaned)
            }
            fun ensureKnownNumber(index: Int) {
                if (chapterNumbers[index] != null) return
                val chNum = chapters[index].chapter_number
                if (chNum.isFinite() && chNum.isKnown()) {
                    chapterNumbers[index] = fromFloat(chNum)?.toRecognizedNumber()
                }
            }

            var start = 0
            while (start < chapters.size) {
                val chNum = chapters[start].chapter_number
                if (chapterNumbers[start] != null || (chNum.isFinite() && chNum.isKnown())) {
                    start++
                    continue
                }
                var end = start + 1
                while (end < chapters.size) {
                    val nextNum = chapters[end].chapter_number
                    if (chapterNumbers[end] != null || (nextNum.isFinite() && nextNum.isKnown())) break
                    end++
                }
                val run = start until end
                for (i in run) ensureVolume(i)
                if (run.first > 0) {
                    ensureKnownNumber(run.first - 1)
                    ensureVolume(run.first - 1)
                }
                if (run.last + 1 < chapters.size) {
                    ensureKnownNumber(run.last + 1)
                    ensureVolume(run.last + 1)
                }
                fillChapterNumberRun(names, chapterNumbers, volumes, run)
                start = end
            }
        }

        for (i in parseIndices) {
            val chapter = chapters[i]
            if (!chapter.chapter_number.isKnown()) {
                val parsed = chapterNumbers[i]?.toString()?.let(::toDouble)?.toFloat()
                if (parsed != null) {
                    chapter.chapter_number = parsed
                }
            }
        }
    }

    /**
     * Recognizes volume and chapter numbers for [chapters] (ordered most to least recent).
     * Shared numbers across three or more structurally identical names are ignored, gaps and
     * bonus/prologue entries are filled from neighbors within the same volume, and numbers the
     * source already gave (`-2` or `> -1`) are kept.
     */
    fun parseChapterNumbers(
        mangaTitle: String,
        chapters: List<SChapter>,
    ): List<ChapterNumbering> {
        if (chapters.isEmpty()) return emptyList()
        val lowerTitle = mangaTitle.lowercase()
        val names = Array(chapters.size) { index -> cleanName(lowerTitle, chapters[index].name) }
        val unknownIndices = ArrayList<Int>()
        for (i in chapters.indices) {
            if (!chapters[i].chapter_number.isKnown()) {
                unknownIndices.add(i)
            }
        }
        val sharedNumbers = findSharedNumbersForUnknown(names, chapters, unknownIndices)
        val chapterNumbers =
            Array(chapters.size) { index ->
                val chNum = chapters[index].chapter_number
                if (chNum.isFinite() && chNum.isKnown()) {
                    fromFloat(chNum)?.toRecognizedNumber()
                } else {
                    val ranges = sharedNumbers?.get(index)
                    val target = if (ranges != null) names[index].removeRanges(ranges) else names[index]
                    parseName(target)
                }
            }
        val volumes =
            Array(chapters.size) { index ->
                extractVolume(names[index])
            }

        fillChapterNumbers(names, chapterNumbers, volumes)
        return List(chapters.size) { index ->
            ChapterNumbering(
                volume = volumes[index]?.let(::formatNumber),
                chapter = chapterNumbers[index]?.toString(),
            )
        }
    }

    /**
     * Converts a [ChapterNumbering.chapter] string to a double. A trailing letter maps to tenths
     * (`.1` for `a` through `.9` for `i`) only when there is no decimal point, e.g. `19a` -> `19.1`
     * and `1.5a` -> `1.5`.
     */
    fun toDouble(number: String): Double {
        val letter = number.last().takeIf { it.isLetter() }
        val value = number.removeSuffix(letter?.toString() ?: "").toDouble()
        val tenths = letter?.let { it - 'a' + 1 }
        return if (tenths != null && tenths < 10 && '.' !in number) value + tenths / 10.0 else value
    }

    /** Reverse of [toDouble] without sub-chapter letters; `null` for unknown or non-finite values. */
    fun fromDouble(chapterNumber: Double): String? {
        if (!chapterNumber.isFinite() || !chapterNumber.isKnown()) return null
        return formatNumber(chapterNumber)
    }

    private fun fromFloat(chapterNumber: Float): String? {
        if (!chapterNumber.isFinite() || !chapterNumber.isKnown()) return null
        val asLong = chapterNumber.toLong()
        if (chapterNumber >= -1e7f && chapterNumber <= 1e7f && chapterNumber == asLong.toFloat()) {
            return asLong.toString()
        }
        return BigDecimal(chapterNumber.toString())
            .setScale(3, RoundingMode.HALF_EVEN)
            .stripTrailingZeros()
            .toPlainString()
    }

    private fun formatNumber(value: Double): String {
        if (!value.isFinite()) return value.toString()
        if (value >= -1e15 && value <= 1e15 && value == floor(value)) {
            return value.toLong().toString()
        }
        return BigDecimal
            .valueOf(value)
            .setScale(3, RoundingMode.HALF_EVEN)
            .stripTrailingZeros()
            .toPlainString()
    }

    private fun String.toRecognizedNumber(): RecognizedNumber {
        val letter = last().takeIf { it.isLetter() }
        return RecognizedNumber(removeSuffix(letter?.toString() ?: "").toDouble(), letter)
    }

    private fun Float.isKnown(): Boolean = this == -2f || this > -1f

    private fun Double.isKnown(): Boolean = this == -2.0 || this > -1.0

    private fun cleanName(
        lowerTitle: String,
        chapterName: String,
    ): String {
        val lower = chapterName.lowercase()
        if (lowerTitle.isEmpty() || lowerTitle !in lower) return lower
        return lower.replace(lowerTitle, "")
    }

    private fun extractVolume(lowerName: String): Double? {
        if (lowerName.indexOf('v') < 0 && lowerName.indexOf('s') < 0) return null
        return volume
            .find(lowerName)
            ?.groupValues
            ?.get(1)
            ?.toDouble()
    }

    private fun String.removeRanges(ranges: List<IntRange>): String {
        if (ranges.isEmpty()) return this
        return ranges.sortedByDescending { it.first }.fold(this) { name, range -> name.replaceRange(range, " ") }
    }

    private fun maskNumbersTemplate(name: String): String {
        val len = name.length
        var firstDigit = -1
        for (i in 0 until len) {
            if (name[i] in '0'..'9') {
                firstDigit = i
                break
            }
        }
        if (firstDigit < 0) return name
        val sb = StringBuilder(len)
        sb.append(name, 0, firstDigit)
        var i = firstDigit
        while (i < len) {
            val c = name[i]
            if (c in '0'..'9') {
                i++
                while (i < len && name[i] in '0'..'9') i++
                if (i + 1 < len && name[i] == '.' && name[i + 1] in '0'..'9') {
                    i += 2
                    while (i < len && name[i] in '0'..'9') i++
                }
                sb.append('#')
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }

    private fun findSharedNumbersForUnknown(
        names: Array<out String?>,
        chapters: List<SChapter>,
        candidateIndices: List<Int>,
    ): Array<List<IntRange>?>? {
        if (candidateIndices.size < 3) return null
        val groups = HashMap<String, MutableList<Int>>()
        for (i in candidateIndices) {
            if (chapters[i].chapter_number.isKnown()) continue
            val template = maskNumbersTemplate(names[i]!!)
            groups.getOrPut(template) { ArrayList() }.add(i)
        }
        var sharedNumbers: Array<List<IntRange>?>? = null
        for (group in groups.values) {
            if (group.size < 3) continue
            val firstName = names[group[0]]!!
            val firstMatches = anyNumber.findAll(firstName).toList()
            if (firstMatches.isEmpty()) continue
            val groupMatches = ArrayList<List<MatchResult>>(group.size)
            groupMatches.add(firstMatches)
            var mismatch = false
            for (g in 1 until group.size) {
                val m = anyNumber.findAll(names[group[g]]!!).toList()
                if (m.size != firstMatches.size) {
                    mismatch = true
                    break
                }
                groupMatches.add(m)
            }
            if (mismatch) continue
            val sharedSlots = ArrayList<Int>(firstMatches.size)
            var hasOtherSlot = false
            for (slot in firstMatches.indices) {
                val expected = firstMatches[slot].value
                var allSame = true
                for (g in 1 until groupMatches.size) {
                    if (groupMatches[g][slot].value != expected) {
                        allSame = false
                        break
                    }
                }
                if (allSame) {
                    sharedSlots.add(slot)
                } else {
                    hasOtherSlot = true
                }
            }
            if (!hasOtherSlot || sharedSlots.isEmpty()) continue
            val removableSlots =
                sharedSlots.filterNot { slot ->
                    chapterPrefix.containsMatchIn(firstName.substring(0, firstMatches[slot].range.first))
                }
            if (removableSlots.isEmpty()) continue
            val target = sharedNumbers ?: arrayOfNulls<List<IntRange>>(names.size).also { sharedNumbers = it }
            for (g in group.indices) {
                val matchesForIdx = groupMatches[g]
                target[group[g]] = removableSlots.map { matchesForIdx[it].range }
            }
        }
        return sharedNumbers
    }

    private fun fillChapterNumbers(
        names: Array<out String?>,
        chapterNumbers: Array<RecognizedNumber?>,
        volumes: Array<Double?>,
    ) {
        chapterNumbers.nullRuns().forEach { run ->
            fillChapterNumberRun(names, chapterNumbers, volumes, run)
        }
    }

    private fun fillChapterNumberRun(
        names: Array<out String?>,
        chapterNumbers: Array<RecognizedNumber?>,
        volumes: Array<Double?>,
        run: IntRange,
    ) {
        val newer = chapterNumbers.getOrNull(run.first - 1)?.takeIf { it.value >= 0 }
        val older = chapterNumbers.getOrNull(run.last + 1)?.takeIf { it.value >= 0 }
        val olderVolume = volumes.getOrNull(run.last + 1)
        val bonuses = run.count { bonus.containsMatchIn(names[it]!!) }
        when {
            newer != null && older != null -> {
                val isSameVolume = volumes[run.first - 1] == olderVolume && volumes.isWithinVolume(run, olderVolume)
                if (newer.value <= older.value || !isSameVolume) return
                val isWhole =
                    newer.letter == null &&
                        older.letter == null &&
                        newer.value % 1.0 == 0.0 &&
                        older.value % 1.0 == 0.0
                if (bonuses == 0 && isWhole && newer.value - older.value - 1 == run.count().toDouble()) {
                    run.forEach { chapterNumbers[it] = RecognizedNumber(older.value + (run.last + 1 - it)) }
                } else {
                    chapterNumbers.fillBetween(run, older.value, minOf(newer.value, floor(older.value) + 1))
                }
            }
            older != null -> {
                if (bonuses < run.count() || !volumes.isWithinVolume(run, olderVolume)) return
                chapterNumbers.fillBetween(run, older.value, floor(older.value) + 1)
            }
            newer != null && newer.value > 0 -> {
                run.filter { prologue.containsMatchIn(names[it]!!) }.forEach {
                    chapterNumbers[it] = RecognizedNumber(0.0)
                    if (volumes[it] == null && volumes[run.first - 1] != null) {
                        volumes[it] = 0.0
                    }
                }
            }
        }
    }

    private fun Array<RecognizedNumber?>.nullRuns(): List<IntRange> {
        val runs = mutableListOf<IntRange>()
        var start = 0
        while (start < size) {
            if (this[start] != null) {
                start++
                continue
            }
            val end = (start..<size).firstOrNull { this[it] != null } ?: size
            runs.add(start..<end)
            start = end
        }
        return runs
    }

    private fun Array<Double?>.isWithinVolume(
        run: IntRange,
        volume: Double?,
    ): Boolean = run.all { this[it] == null || this[it] == volume }

    private fun Array<RecognizedNumber?>.fillBetween(
        run: IntRange,
        lower: Double,
        upper: Double,
    ) {
        val tenths = (5..9).map { floor(lower) + it / 10.0 }.filter { it > lower && it < upper }
        if (tenths.size >= run.count()) {
            run.reversed().forEachIndexed { index, chapter ->
                this[chapter] = RecognizedNumber(round(tenths[index] * 10) / 10)
            }
            return
        }
        val step = (upper - lower) / (run.count() + 1)
        run.forEach { this[it] = RecognizedNumber(round((lower + step * (run.last + 1 - it)) * 1000) / 1000) }
    }

    private fun parseName(name: String): RecognizedNumber? {
        val withoutVolume =
            if (name.indexOf('v') >= 0 || name.indexOf('s') >= 0) {
                volume.replace(name, " ")
            } else {
                name
            }
        val partMatch = if ("part" in withoutVolume) part.find(withoutVolume) else null
        val partLetter =
            partMatch
                ?.groupValues
                ?.get(1)
                ?.let(::parsePart)
                ?.takeIf { it in 1..26 }
                ?.let { 'a' + it - 1 }
        if (partMatch != null && partLetter != null) {
            parseNumber(withoutVolume.removeRange(partMatch.range))?.let { parsed ->
                return if (parsed.letter == null) parsed.copy(letter = partLetter) else parsed
            }
        }
        return parseNumber(withoutVolume)
    }

    private fun parsePart(part: String): Int = part.toIntOrNull() ?: (romanNumerals.indexOf(part) + 1)

    private fun parseNumber(name: String): RecognizedNumber? {
        val cleanName =
            name
                .trim()
                .replace(',', '.')
                .replace('-', '.')
                .replace(unwantedWhiteSpace, "")

        val first = number.find(cleanName) ?: return null
        val second = first.next()
        if (second != null) {
            val withoutTags = if ("ver" in cleanName) unwanted.replace(cleanName, "") else cleanName
            ((if ("ch." in withoutTags) basic.find(withoutTags) else null) ?: number.find(withoutTags))
                ?.let { return it.toRecognizedNumber() }
        }
        return first.toRecognizedNumber()
    }

    private fun MatchResult.toRecognizedNumber(): RecognizedNumber {
        val (whole, decimal, alpha) = destructured
        val value = whole.toDouble() + (decimal.toDoubleOrNull() ?: 0.0)
        return when {
            decimal.isEmpty() && "extra" in alpha -> RecognizedNumber(value + 0.99)
            decimal.isEmpty() && "omake" in alpha -> RecognizedNumber(value + 0.98)
            decimal.isEmpty() && "special" in alpha -> RecognizedNumber(value + 0.97)
            else -> RecognizedNumber(value, alpha.trimStart('.').singleOrNull()?.takeIf { it in 'a'..'i' })
        }
    }
}
