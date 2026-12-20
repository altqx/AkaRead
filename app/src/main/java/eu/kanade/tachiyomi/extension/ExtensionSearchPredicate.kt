package eu.kanade.tachiyomi.extension

import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.source.online.HttpSource

internal fun matchesExtensionQuery(
    extension: Extension,
    query: String,
): Boolean {
    val subqueries =
        query
            .split(',')
            .map { it.trim() }
            .filterNot { it.isBlank() }

    if (subqueries.isEmpty()) return true

    return subqueries.any { subquery ->
        if (extension.name.contains(subquery, ignoreCase = true)) return@any true
        val queryId = subquery.toLongOrNull()

        when (extension) {
            is Extension.Installed ->
                extension.sources.any { source ->
                    source.name.contains(subquery, ignoreCase = true) ||
                        (source as? HttpSource)?.baseUrl?.contains(subquery, ignoreCase = true) == true ||
                        (source as? HttpSource)?.getHomeUrl()?.contains(subquery, ignoreCase = true) == true ||
                        (queryId != null && source.id == queryId)
                }

            is Extension.Available ->
                extension.sources.any { source ->
                    source.name.contains(subquery, ignoreCase = true) ||
                        source.baseUrl.contains(subquery, ignoreCase = true) ||
                        (queryId != null && source.id == queryId)
                }

            is Extension.Untrusted -> false
            is Extension.NotLoaded -> false
        }
    }
}
