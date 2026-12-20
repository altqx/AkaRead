package eu.kanade.tachiyomi.smartsearch

import eu.kanade.tachiyomi.data.database.DatabaseHelper
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.util.lang.toNormalized
import info.debatty.java.stringsimilarity.NormalizedLevenshtein
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.supervisorScope
import uy.kohesive.injekt.injectLazy
import java.util.Locale
import kotlin.coroutines.CoroutineContext

class SmartSearchEngine(
    parentContext: CoroutineContext,
    val extraSearchParams: String? = null,
) : CoroutineScope {
    override val coroutineContext: CoroutineContext = parentContext + Job() + Dispatchers.Default

    private val db: DatabaseHelper by injectLazy()

    suspend fun normalSearch(
        source: CatalogueSource,
        title: String,
    ): SManga? {
        val titleNormalized = title.toNormalized().trim()
        val eligibleManga =
            supervisorScope {
                val searchQuery = buildSearchQuery(titleNormalized, extraSearchParams)
                val searchResults =
                    source.getSearchManga(1, searchQuery, source.getFilterList())

                if (searchResults.mangas.size == 1) {
                    return@supervisorScope listOf(SearchEntry(searchResults.mangas.first(), 1.0))
                }

                searchResults.mangas
                    .map {
                        val normalizedDistance =
                            normalizedLevenshtein.similarity(titleNormalized, it.title.toNormalized().trim())
                        SearchEntry(it, normalizedDistance)
                    }.filter { (_, normalizedDistance) ->
                        normalizedDistance >= MIN_NORMAL_ELIGIBLE_THRESHOLD
                    }
            }

        return eligibleManga.maxByOrNull { it.dist }?.manga
    }

    suspend fun deepSearch(
        source: CatalogueSource,
        title: String,
    ): SManga? =
        executeDeepSearch(
            title = title,
            extraSearchParams = extraSearchParams,
            threshold = MIN_SMART_ELIGIBLE_THRESHOLD,
            titleSelector = { it.title },
            searchAction = { query ->
                source.getSearchManga(1, query, source.getFilterList()).mangas
            },
        )

    /**
     * Returns a manga from the database for the given manga from network. It creates a new entry
     * if the manga is not yet in the database.
     *
     * @param sManga the manga from the source.
     * @return a manga from the database.
     */
    suspend fun networkToLocalManga(
        sManga: SManga,
        sourceId: Long,
    ): Manga {
        var localManga = db.getManga(sManga.url, sourceId).executeAsBlocking()
        if (localManga == null) {
            val newManga = Manga.create(sManga.url, sManga.title, sourceId)
            newManga.copyFrom(sManga)
            val result = db.insertManga(newManga).executeAsBlocking()
            newManga.id = result.insertedId()
            localManga = newManga
        }
        return localManga
    }

    companion object {
        const val MIN_SMART_ELIGIBLE_THRESHOLD = 0.4
        const val MIN_NORMAL_ELIGIBLE_THRESHOLD = 0.4
        const val DEEP_SEARCH_STRONG_MATCH_THRESHOLD = 0.85

        private val normalizedLevenshtein = NormalizedLevenshtein()
        private val titleRegex = Regex("[^a-zA-Z0-9- ]")
        private val titleUnicodeRegex = Regex("[^\\p{L}0-9- ]")
        private val consecutiveSpacesRegex = Regex(" +")
        private val chapterRefCyrillicRegex = Regex("""((- часть|- глава) \d*)""")
        private val subtitleSeparatorRegex = Regex("""\s*[:|–—~]\s*|\s+-\s+""")

        fun buildSearchQuery(
            query: String,
            extraSearchParams: String?,
        ): String {
            val trimmedQuery = query.trim()
            val trimmedExtra = extraSearchParams?.trim().orEmpty()
            return when {
                trimmedExtra.isEmpty() -> trimmedQuery
                trimmedQuery.isEmpty() -> trimmedExtra
                else -> "$trimmedQuery $trimmedExtra"
            }
        }

        fun cleanDeepSearchTitle(title: String): String {
            val preTitle = title.toNormalized().lowercase(Locale.ROOT)
            var cleanedTitle = removeTextInBrackets(preTitle, readForward = true)
            if (cleanedTitle.trim().length <= 5) {
                cleanedTitle = removeTextInBrackets(preTitle, readForward = false)
            }

            cleanedTitle = cleanedTitle.replace(chapterRefCyrillicRegex, " ").trim()

            val cleanedAscii = cleanedTitle.replace(titleRegex, " ").replace(consecutiveSpacesRegex, " ").trim()
            cleanedTitle =
                if (cleanedAscii.length <= 5) {
                    cleanedTitle.replace(titleUnicodeRegex, " ")
                } else {
                    cleanedAscii
                }

            return cleanedTitle
                .replace(" - ", " ")
                .replace(consecutiveSpacesRegex, " ")
                .trim()
        }

        fun stripSubtitle(title: String): String? {
            val withoutBrackets =
                removeTextInBrackets(title.toNormalized(), readForward = true)
                    .trim()
                    .ifEmpty { removeTextInBrackets(title.toNormalized(), readForward = false).trim() }
            val parts = withoutBrackets.split(subtitleSeparatorRegex, limit = 2)
            if (parts.size < 2) return null
            val head = cleanDeepSearchTitle(parts[0])
            return head.takeIf { it.length >= 2 }
        }

        fun buildDeepSearchFallbackQueries(title: String): List<String> {
            val exactNormalized = title.toNormalized().trim()
            val cleanedTitle = cleanDeepSearchTitle(title)
            if (cleanedTitle.isEmpty()) return emptyList()

            val subtitleStripped = stripSubtitle(title)
            val words = cleanedTitle.split(" ").filter { it.isNotBlank() }
            val largestWords = words.sortedByDescending { it.length }

            return buildList {
                add(cleanedTitle)
                if (subtitleStripped != null) {
                    add(subtitleStripped)
                }
                add(largestWords.take(2).joinToString(" "))
                add(largestWords.take(1).joinToString(" "))
                add(words.take(2).joinToString(" "))
                add(words.take(1).joinToString(" "))
            }.map { it.trim() }
                .filter { it.isNotEmpty() && !it.equals(exactNormalized, ignoreCase = true) }
                .distinct()
        }

        suspend fun <T> executeDeepSearch(
            title: String,
            extraSearchParams: String? = null,
            threshold: Double = MIN_SMART_ELIGIBLE_THRESHOLD,
            titleSelector: (T) -> String,
            searchAction: suspend (String) -> List<T>,
        ): T? {
            val exactTitle = title.toNormalized().trim()
            if (exactTitle.isEmpty()) return null
            val exactCandidates =
                try {
                    searchAction(buildSearchQuery(exactTitle, extraSearchParams))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }

            val exactMatch =
                if (exactCandidates.size == 1) {
                    exactCandidates.first()
                } else {
                    exactCandidates
                        .map { it to normalizedLevenshtein.similarity(exactTitle, titleSelector(it).toNormalized().trim()) }
                        .filter { (_, score) -> score >= threshold }
                        .maxByOrNull { (_, score) -> score }
                        ?.first
                }
            if (exactMatch != null) return exactMatch

            val cleanedTarget = cleanDeepSearchTitle(title)
            val targetBase = stripSubtitle(title) ?: cleanedTarget
            val fallbackQueries = buildDeepSearchFallbackQueries(title)
            var bestCandidate: T? = null
            var bestScore = -1.0

            for (query in fallbackQueries) {
                currentCoroutineContext().ensureActive()
                val candidates =
                    try {
                        searchAction(buildSearchQuery(query, extraSearchParams))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        continue
                    }

                for (candidate in candidates) {
                    val cleanedCandidate = cleanDeepSearchTitle(titleSelector(candidate))
                    if (cleanedCandidate.isEmpty()) continue
                    val score =
                        maxOf(
                            normalizedLevenshtein.similarity(cleanedTarget, cleanedCandidate),
                            normalizedLevenshtein.similarity(targetBase, cleanedCandidate),
                        )
                    if (score >= threshold && score > bestScore) {
                        bestScore = score
                        bestCandidate = candidate
                    }
                }

                if (bestScore >= DEEP_SEARCH_STRONG_MATCH_THRESHOLD) {
                    return bestCandidate
                }
            }

            return bestCandidate
        }

        private fun removeTextInBrackets(
            text: String,
            readForward: Boolean,
        ): String {
            val openingChars = if (readForward) "([<{" else ")]}>"
            val closingChars = if (readForward) ")]}>" else "([<{"
            var depth = 0

            return buildString {
                for (char in if (readForward) text else text.reversed()) {
                    when (char) {
                        in openingChars -> depth++
                        in closingChars -> if (depth > 0) depth--
                        else ->
                            if (depth == 0) {
                                if (readForward) append(char) else insert(0, char)
                            }
                    }
                }
            }
        }
    }
}

data class SearchEntry(
    val manga: SManga,
    val dist: Double,
)
