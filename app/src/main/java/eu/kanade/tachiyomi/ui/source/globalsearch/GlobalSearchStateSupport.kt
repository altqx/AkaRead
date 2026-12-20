package eu.kanade.tachiyomi.ui.source.globalsearch

import eu.kanade.tachiyomi.source.CatalogueSource
import java.util.Locale

internal data class GlobalSearchProgress(
    val progress: Int,
    val total: Int,
) {
    val remaining: Int
        get() = (total - progress).coerceAtLeast(0)
}

internal fun computeGlobalSearchProgress(items: List<GlobalSearchItem>): GlobalSearchProgress {
    val completed = items.count { it.isComplete }
    return GlobalSearchProgress(progress = completed, total = items.size)
}

internal fun filterGlobalSearchItems(
    items: List<GlobalSearchItem>,
    showOnlyResults: Boolean,
): List<GlobalSearchItem> = if (showOnlyResults) items.filter { !it.results.isNullOrEmpty() } else items

internal fun mergeGlobalSearchItems(
    sources: List<CatalogueSource>,
    cachedBySourceId: Map<Long, GlobalSearchItem>,
    pinnedSourceIds: Set<String>,
    loadTimes: Map<Long, Long>,
    createPlaceholder: (CatalogueSource) -> GlobalSearchItem,
): List<GlobalSearchItem> =
    sources
        .map { source ->
            val cached = cachedBySourceId[source.id]
            if (cached != null && cached.isComplete) cached else createPlaceholder(source)
        }.sortGlobalSearchItems(pinnedSourceIds, loadTimes)

internal fun List<GlobalSearchItem>.sortGlobalSearchItems(
    pinnedSourceIds: Set<String>,
    loadTimes: Map<Long, Long>,
): List<GlobalSearchItem> =
    sortedWith(
        compareBy(
            { it.results.isNullOrEmpty() },
            { it.source.id.toString() !in pinnedSourceIds },
            { loadTimes[it.source.id] ?: 0L },
            { "${it.source.name.lowercase(Locale.getDefault())} (${it.source.lang})" },
        ),
    )
