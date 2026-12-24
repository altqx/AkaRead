package app.akaread.util.chapter

import app.akaread.data.database.models.Chapter

data class VolumeSection<T>(
    val volumeNumber: Int?,
    val label: String,
    val chapters: List<T>,
    val readCount: Int,
) {
    val totalCount: Int
        get() = chapters.size

    val unreadCount: Int
        get() = (totalCount - readCount).coerceAtLeast(0)

    val isFullyRead: Boolean
        get() = chapters.isNotEmpty() && readCount == chapters.size
}

data class VolumeTrackerProgress(
    val highestCompletedVolume: Int,
    val completedVolumes: List<Int>,
    val totalVolumes: Int,
)

object VolumeGroupingEngine {
    private val fullWidthDigits =
        mapOf(
            '０' to '0',
            '１' to '1',
            '２' to '2',
            '３' to '3',
            '４' to '4',
            '５' to '5',
            '６' to '6',
            '７' to '7',
            '８' to '8',
            '９' to '9',
        )

    private val namedVolumeRegex =
        Regex(
            """(?:^|[\s\-_\[\(])(?:vol(?:ume)?\.?|tome|tomo|band|book|bk\.?)\s*0*(\d+)(?=$|[\s\-_\]\)\.,:;]|ch|ep|#|/)""",
            RegexOption.IGNORE_CASE,
        )

    private val shortVolumeRegex =
        Regex(
            """(?:^|[\s\-_\[\(])v\.?\s*0*(\d+)(?=$|[\s\-_\]\)\.,:;]|ch|ep|#|/)""",
            RegexOption.IGNORE_CASE,
        )

    private val cjkVolumeRegex =
        Regex("""(?:第\s*0*(\d+)\s*[巻卷冊册]|(?:^|[\s\-_\[\(])0*(\d+)\s*[巻卷])""")

    fun parseVolumeNumber(
        chapterName: String,
        explicitVolume: Int? = null,
    ): Int? {
        if (explicitVolume != null && explicitVolume >= 0) {
            return explicitVolume
        }
        val normalized = normalizeDigits(chapterName).trim()
        if (normalized.isEmpty()) return null

        namedVolumeRegex.find(normalized)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
        cjkVolumeRegex.find(normalized)?.let { match ->
            val raw = match.groupValues[1].ifEmpty { match.groupValues[2] }
            raw.toIntOrNull()?.let { return it }
        }
        shortVolumeRegex.find(normalized)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
        return null
    }

    fun parseVolumeNumber(chapter: Chapter): Int? = parseVolumeNumber(chapter.name)

    fun groupChapters(
        chapters: List<Chapter>,
        ascending: Boolean = true,
        ungroupedLabel: String = "Ungrouped",
        volumeLabel: (Int) -> String = { "Volume $it" },
        volumeExtractor: (Chapter) -> Int? = ::parseVolumeNumber,
    ): List<VolumeSection<Chapter>> =
        groupItems(
            items = chapters,
            ascending = ascending,
            ungroupedLabel = ungroupedLabel,
            volumeLabel = volumeLabel,
            volumeExtractor = volumeExtractor,
            isRead = { it.read },
        )

    fun <T> groupItems(
        items: List<T>,
        ascending: Boolean = true,
        ungroupedLabel: String = "Ungrouped",
        volumeLabel: (Int) -> String = { "Volume $it" },
        volumeExtractor: (T) -> Int?,
        isRead: (T) -> Boolean,
    ): List<VolumeSection<T>> {
        if (items.isEmpty()) return emptyList()

        val grouped = LinkedHashMap<Int?, MutableList<T>>()
        for (item in items) {
            val vol = volumeExtractor(item)
            grouped.getOrPut(vol) { mutableListOf() }.add(item)
        }

        val orderedKeys =
            grouped.keys
                .filterNotNull()
                .let { if (ascending) it.sorted() else it.sortedDescending() }

        val sections = ArrayList<VolumeSection<T>>(grouped.size)
        for (vol in orderedKeys) {
            val volItems = grouped[vol].orEmpty()
            sections.add(
                VolumeSection(
                    volumeNumber = vol,
                    label = volumeLabel(vol),
                    chapters = volItems,
                    readCount = volItems.count(isRead),
                ),
            )
        }

        val ungrouped = grouped[null]
        if (!ungrouped.isNullOrEmpty()) {
            sections.add(
                VolumeSection(
                    volumeNumber = null,
                    label = ungroupedLabel,
                    chapters = ungrouped,
                    readCount = ungrouped.count(isRead),
                ),
            )
        }

        return sections
    }

    fun computeHighestCompletedVolume(
        chapters: List<Chapter>,
        volumeExtractor: (Chapter) -> Int? = ::parseVolumeNumber,
    ): Int = computeTrackerProgress(chapters, volumeExtractor).highestCompletedVolume

    fun computeTrackerProgress(
        chapters: List<Chapter>,
        volumeExtractor: (Chapter) -> Int? = ::parseVolumeNumber,
    ): VolumeTrackerProgress {
        val sections = groupChapters(chapters, ascending = true, volumeExtractor = volumeExtractor)
        val numbered = sections.filter { (it.volumeNumber ?: -1) > 0 }
        val completed = numbered.filter { it.isFullyRead }.mapNotNull { it.volumeNumber }.sorted()
        return VolumeTrackerProgress(
            highestCompletedVolume = completed.lastOrNull() ?: 0,
            completedVolumes = completed,
            totalVolumes = numbered.size,
        )
    }

    private fun normalizeDigits(input: String): String {
        var changed = false
        for (ch in input) {
            if (ch in fullWidthDigits) {
                changed = true
                break
            }
        }
        if (!changed) return input
        return buildString(input.length) {
            for (ch in input) {
                append(fullWidthDigits[ch] ?: ch)
            }
        }
    }
}
