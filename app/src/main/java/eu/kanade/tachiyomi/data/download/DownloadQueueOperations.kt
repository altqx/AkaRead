package eu.kanade.tachiyomi.data.download

data class DownloadSourceGroup<T>(
    val sourceId: Long,
    val sourceName: String,
    val items: List<T>,
)

enum class DownloadQueueSort {
    UploadDateNewest,
    UploadDateOldest,
    ChapterNumberAscending,
    ChapterNumberDescending,
}

fun <T> groupDownloadsBySource(
    items: List<T>,
    sourceId: (T) -> Long,
    sourceName: (T) -> String,
): List<DownloadSourceGroup<T>> {
    if (items.isEmpty()) return emptyList()
    return items
        .groupBy(sourceId)
        .map { (id, groupItems) ->
            DownloadSourceGroup(
                sourceId = id,
                sourceName = sourceName(groupItems.first()),
                items = groupItems,
            )
        }
}

fun <T> moveItemInSourceSection(
    items: List<T>,
    target: T,
    toTop: Boolean,
    sourceId: (T) -> Long,
): List<T> {
    if (target !in items) return items
    val targetSource = sourceId(target)
    return groupDownloadsBySource(items, sourceId) { "" }.flatMap { group ->
        if (group.sourceId != targetSource) {
            group.items
        } else {
            val others = group.items.filterNot { it == target }
            if (toTop) listOf(target) + others else others + target
        }
    }
}

fun <T> moveSeriesInQueue(
    items: List<T>,
    seriesId: Long,
    toTop: Boolean,
    mangaId: (T) -> Long,
): List<T> {
    val (selectedSeries, otherSeries) = items.partition { mangaId(it) == seriesId }
    if (selectedSeries.isEmpty()) return items
    return if (toTop) selectedSeries + otherSeries else otherSeries + selectedSeries
}

fun <T> removeSeriesFromQueue(
    items: List<T>,
    seriesId: Long,
    mangaId: (T) -> Long,
): Pair<List<T>, List<T>> = items.partition { mangaId(it) != seriesId }

fun <T, R : Comparable<R>> sortDownloadsWithinSources(
    items: List<T>,
    sourceId: (T) -> Long,
    selector: (T) -> R?,
    reverse: Boolean = false,
): List<T> =
    groupDownloadsBySource(items, sourceId) { "" }.flatMap { group ->
        group.items.sortedBy(selector).let { if (reverse) it.reversed() else it }
    }

fun <T> sortDownloadsWithinSources(
    items: List<T>,
    sort: DownloadQueueSort,
    sourceId: (T) -> Long,
    dateUpload: (T) -> Long,
    chapterNumber: (T) -> Float,
): List<T> =
    when (sort) {
        DownloadQueueSort.UploadDateNewest ->
            sortDownloadsWithinSources(items, sourceId, dateUpload, reverse = true)
        DownloadQueueSort.UploadDateOldest ->
            sortDownloadsWithinSources(items, sourceId, dateUpload, reverse = false)
        DownloadQueueSort.ChapterNumberAscending ->
            sortDownloadsWithinSources(items, sourceId, chapterNumber, reverse = false)
        DownloadQueueSort.ChapterNumberDescending ->
            sortDownloadsWithinSources(items, sourceId, chapterNumber, reverse = true)
    }

fun <T> reorderSourceSections(
    sections: List<DownloadSourceGroup<T>>,
    fromSourceId: Long,
    toSourceId: Long,
): List<DownloadSourceGroup<T>> {
    val fromIndex = sections.indexOfFirst { it.sourceId == fromSourceId }
    val toIndex = sections.indexOfFirst { it.sourceId == toSourceId }
    if (fromIndex == -1 || toIndex == -1 || fromIndex == toIndex) return sections
    return sections.toMutableList().apply {
        add(toIndex, removeAt(fromIndex))
    }
}

fun <T, K> reorderItemWithinSource(
    sections: List<DownloadSourceGroup<T>>,
    fromKey: K,
    toKey: K,
    key: (T) -> K,
): List<DownloadSourceGroup<T>> {
    val sectionIndex = sections.indexOfFirst { section -> section.items.any { key(it) == fromKey } }
    if (sectionIndex == -1) return sections
    val section = sections[sectionIndex]
    val toIndex = section.items.indexOfFirst { key(it) == toKey }
    if (toIndex == -1) return sections
    val fromIndex = section.items.indexOfFirst { key(it) == fromKey }
    if (fromIndex == toIndex) return sections
    val reordered =
        section.items.toMutableList().apply {
            add(toIndex, removeAt(fromIndex))
        }
    return sections.toMutableList().apply {
        set(sectionIndex, section.copy(items = reordered))
    }
}

fun <T, K> reorderItemsByKeys(
    items: List<T>,
    orderedKeys: List<K>,
    key: (T) -> K,
): List<T> {
    if (items.isEmpty()) return emptyList()
    val byKey = items.associateBy(key)
    val reordered = orderedKeys.mapNotNull { byKey[it] }
    val seen = reordered.map(key).toHashSet()
    val remaining = items.filter { key(it) !in seen }
    return reordered + remaining
}
