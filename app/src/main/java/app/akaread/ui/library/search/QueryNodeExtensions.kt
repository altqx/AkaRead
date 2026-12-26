package app.akaread.ui.library.search

import app.akaread.data.database.models.LibraryManga
import app.akaread.data.database.models.Manga
import app.akaread.ui.library.LibraryItem
import app.akaread.ui.library.MangaSearchCache
import app.akaread.util.lang.toNormalized
import eu.kanade.tachiyomi.source.model.SManga
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private val ORIGINAL_LANGUAGE_PREFIXES =
    setOf("origlang", "orig_lang", "originallanguage", "original_language")
private val CONTENT_RATING_PREFIXES =
    setOf("rating", "contentrating", "content_rating", "content")
private val EXTRA_INFO_PREFIXES =
    setOf("info", "extrainfo", "extra")

private val ALL_CONTENT_RATING_TERMS =
    SManga.ContentRating.entries.flatMap(::contentRatingSearchTerms).toSet()

private const val MAX_LOCALE_CACHE_BUCKETS = 16
private const val MAX_LANGUAGE_CACHE_ENTRIES = 512
private const val MAX_COMPILED_QUERY_CACHE = 64

private class LanguageTermsEntry(
    val raw: List<String>,
    val normalized: List<String>,
    val normalizedLowerSet: Set<String>,
)

private val languageTermsCache =
    ConcurrentHashMap<Locale, ConcurrentHashMap<String, LanguageTermsEntry>>()

private enum class ExtraPrefixKind {
    NONE,
    ORIGINAL_LANGUAGE,
    CONTENT_RATING,
    EXTRA_INFO,
    CUSTOM_KEY,
}

private class CachedDateRange(
    val zoneId: ZoneId,
    val dayStartMillis: Long,
    val nextDayStartMillis: Long,
)

private class CachedRelativeDateRange(
    val zoneId: ZoneId,
    val todayStartMillis: Long,
    val tomorrowStartMillis: Long,
    val targetDayStartMillis: Long,
    val targetNextDayStartMillis: Long,
    val overflowFallback: Boolean,
)

private sealed interface CompiledQueryNode {
    data object Empty : CompiledQueryNode

    class And(
        val children: Array<CompiledQueryNode>,
    ) : CompiledQueryNode

    class Or(
        val children: Array<CompiledQueryNode>,
    ) : CompiledQueryNode

    class Not(
        val child: CompiledQueryNode,
    ) : CompiledQueryNode

    class General(
        val value: String,
        val normalizedValue: String,
        val normalizedLower: String,
        val trimmedNormalized: String,
        val negated: Boolean,
        val prefixKind: ExtraPrefixKind,
        val prefix: String,
        val suffix: String,
        val canMatchExactContentRating: Boolean,
    ) : CompiledQueryNode

    class Field(
        val field: MangaField,
        val value: String,
        val normalizedValue: String,
        val negated: Boolean,
        val parsedSourceId: Long?,
    ) : CompiledQueryNode

    class Comparison(
        val field: ComparisonField,
        val value: String,
        val comparator: Comparator,
        val negated: Boolean,
        val longValue: Long?,
        val intValue: Int?,
        val floatValue: Float?,
        val parsedDate: LocalDate?,
    ) : CompiledQueryNode {
        @Volatile
        private var dateRangeCache: CachedDateRange? = null

        @Volatile
        private var relativeDateRangeCache: CachedRelativeDateRange? = null

        fun matchDate(
            timestamp: Long,
            zoneId: ZoneId,
        ): Boolean? {
            val date = parsedDate ?: return null
            val cached = dateRangeCache
            val range =
                if (cached != null && cached.zoneId == zoneId) {
                    cached
                } else {
                    val start = date.atStartOfDay(zoneId).toInstant().toEpochMilli()
                    val nextStart = date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
                    CachedDateRange(zoneId, start, nextStart).also { dateRangeCache = it }
                }
            return compareTimestampToDayRange(timestamp, range.dayStartMillis, range.nextDayStartMillis, comparator)
        }

        fun matchNextUpdate(
            timestamp: Long,
            nowMillis: Long,
            zoneId: ZoneId,
        ): Boolean? {
            val relativeDays = longValue
            if (relativeDays != null) {
                val cached = relativeDateRangeCache
                val range =
                    if (cached != null &&
                        cached.zoneId == zoneId &&
                        nowMillis >= cached.todayStartMillis &&
                        nowMillis < cached.tomorrowStartMillis
                    ) {
                        cached
                    } else {
                        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
                        val todayStart = today.atStartOfDay(zoneId).toInstant().toEpochMilli()
                        val tomorrowStart = today.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
                        val computed =
                            runCatching {
                                val target = today.plusDays(relativeDays)
                                val targetStart = target.atStartOfDay(zoneId).toInstant().toEpochMilli()
                                val targetNextStart = target.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
                                CachedRelativeDateRange(
                                    zoneId = zoneId,
                                    todayStartMillis = todayStart,
                                    tomorrowStartMillis = tomorrowStart,
                                    targetDayStartMillis = targetStart,
                                    targetNextDayStartMillis = targetNextStart,
                                    overflowFallback = false,
                                )
                            }.getOrElse {
                                CachedRelativeDateRange(
                                    zoneId = zoneId,
                                    todayStartMillis = todayStart,
                                    tomorrowStartMillis = tomorrowStart,
                                    targetDayStartMillis = 0L,
                                    targetNextDayStartMillis = 0L,
                                    overflowFallback = true,
                                )
                            }
                        relativeDateRangeCache = computed
                        computed
                    }
                if (range.overflowFallback) {
                    val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
                    val targetDate = Instant.ofEpochMilli(timestamp).atZone(zoneId).toLocalDate()
                    return comparator.apply(ChronoUnit.DAYS.between(today, targetDate), relativeDays)
                }
                return compareTimestampToDayRange(
                    timestamp = timestamp,
                    dayStartMillis = range.targetDayStartMillis,
                    nextDayStartMillis = range.targetNextDayStartMillis,
                    comparator = comparator,
                )
            }
            return matchDate(timestamp, zoneId)
        }
    }
}

private fun compareTimestampToDayRange(
    timestamp: Long,
    dayStartMillis: Long,
    nextDayStartMillis: Long,
    comparator: Comparator,
): Boolean =
    when (comparator) {
        Comparator.GTE -> timestamp >= dayStartMillis
        Comparator.LT -> timestamp < dayStartMillis
        Comparator.GT -> timestamp >= nextDayStartMillis
        Comparator.LTE -> timestamp < nextDayStartMillis
        Comparator.EQ -> timestamp >= dayStartMillis && timestamp < nextDayStartMillis
    }

@Volatile
private var lastCompiledQuery: Pair<QueryNode, CompiledQueryNode>? = null

private val compiledQueryCache = ConcurrentHashMap<QueryNode, CompiledQueryNode>()

private fun QueryNode.compiled(): CompiledQueryNode {
    val last = lastCompiledQuery
    if (last != null && last.first === this) {
        return last.second
    }
    compiledQueryCache[this]?.let { existing ->
        lastCompiledQuery = this to existing
        return existing
    }
    val compiled = compileNode(this)
    if (compiledQueryCache.size >= MAX_COMPILED_QUERY_CACHE) {
        compiledQueryCache.clear()
    }
    compiledQueryCache[this] = compiled
    lastCompiledQuery = this to compiled
    return compiled
}

private fun compileNode(node: QueryNode): CompiledQueryNode =
    when (node) {
        is EmptyQueryNode -> CompiledQueryNode.Empty
        is AndNode -> CompiledQueryNode.And(Array(node.children.size) { compileNode(node.children[it]) })
        is OrNode -> CompiledQueryNode.Or(Array(node.children.size) { compileNode(node.children[it]) })
        is NotNode -> CompiledQueryNode.Not(compileNode(node.child))
        is GeneralQueryNode -> compileGeneral(node)
        is FieldQueryNode ->
            CompiledQueryNode.Field(
                field = node.field,
                value = node.value,
                normalizedValue = node.value.toNormalized(),
                negated = node.negated,
                parsedSourceId = if (node.field == MangaField.SOURCE_ID) node.value.toLongOrNull() else null,
            )
        is ComparisonQueryNode -> {
            val longVal =
                if (node.field == ComparisonField.ID || node.field == ComparisonField.NEXT_UPDATE) {
                    node.value.toLongOrNull()
                } else {
                    null
                }
            val intVal =
                when (node.field) {
                    ComparisonField.UNREAD,
                    ComparisonField.READ,
                    ComparisonField.TOTAL,
                    ComparisonField.FETCH_INTERVAL,
                    -> node.value.toIntOrNull()
                    else -> null
                }
            val floatVal = if (node.field == ComparisonField.SCORE) node.value.toFloatOrNull() else null
            val parsedDate =
                if (node.field == ComparisonField.DATE_ADDED ||
                    (node.field == ComparisonField.NEXT_UPDATE && longVal == null)
                ) {
                    runCatching { LocalDate.parse(node.value) }.getOrNull()
                } else {
                    null
                }
            CompiledQueryNode.Comparison(
                field = node.field,
                value = node.value,
                comparator = node.queryComparator,
                negated = node.negated,
                longValue = longVal,
                intValue = intVal,
                floatValue = floatVal,
                parsedDate = parsedDate,
            )
        }
    }

private fun compileGeneral(node: GeneralQueryNode): CompiledQueryNode.General {
    val normalized = node.value.toNormalized()
    val trimmed = normalized.trim()
    val colonIndex = normalized.indexOf(':')
    var prefixKind = ExtraPrefixKind.NONE
    var prefix = ""
    var suffix = ""
    if (colonIndex > 0) {
        prefix = normalized.substring(0, colonIndex).trim().lowercase(Locale.ROOT)
        suffix = normalized.substring(colonIndex + 1).trim()
        prefixKind =
            when (prefix) {
                in ORIGINAL_LANGUAGE_PREFIXES -> ExtraPrefixKind.ORIGINAL_LANGUAGE
                in CONTENT_RATING_PREFIXES -> ExtraPrefixKind.CONTENT_RATING
                in EXTRA_INFO_PREFIXES -> ExtraPrefixKind.EXTRA_INFO
                else -> if (suffix.isNotEmpty()) ExtraPrefixKind.CUSTOM_KEY else ExtraPrefixKind.NONE
            }
    }
    val normalizedLower = normalized.lowercase(Locale.ROOT)
    val canMatchRating =
        trimmed.isNotEmpty() && ALL_CONTENT_RATING_TERMS.contains(trimmed.lowercase(Locale.ROOT))
    return CompiledQueryNode.General(
        value = node.value,
        normalizedValue = normalized,
        normalizedLower = normalizedLower,
        trimmedNormalized = trimmed,
        negated = node.negated,
        prefixKind = prefixKind,
        prefix = prefix,
        suffix = suffix,
        canMatchExactContentRating = canMatchRating,
    )
}

fun QueryNode.matches(
    item: LibraryItem,
    nowMillis: Long = System.currentTimeMillis(),
): Boolean =
    compiled().matchesItem(
        item = item,
        nowMillis = nowMillis,
    )

internal fun QueryNode.matchesWithCache(
    manga: LibraryManga,
    cache: MangaSearchCache,
    normalizedSourceName: String = "",
    fallbackLanguage: String? = null,
    nowMillis: Long = System.currentTimeMillis(),
): Boolean =
    compiled().matchesCached(
        manga = manga,
        cache = cache,
        normalizedSourceName = normalizedSourceName,
        fallbackLanguage = fallbackLanguage,
        nowMillis = nowMillis,
    )

internal fun QueryNode.matches(
    manga: LibraryManga,
    fallbackLanguage: () -> String? = { null },
    matchesGenre: (String) -> Boolean = { query ->
        manga.genres.any { it.toNormalized().contains(query, ignoreCase = true) }
    },
    matchesSource: (String) -> Boolean = { false },
    sourceName: () -> String = { "" },
    matchesSeriesType: (String) -> Boolean = { false },
    nowMillis: Long = System.currentTimeMillis(),
): Boolean =
    compiled().matchesManga(
        manga = manga,
        fallbackLanguage = fallbackLanguage,
        matchesGenre = matchesGenre,
        matchesSource = matchesSource,
        sourceName = sourceName,
        matchesSeriesType = matchesSeriesType,
        nowMillis = nowMillis,
    )

private fun CompiledQueryNode.matchesCached(
    manga: LibraryManga,
    cache: MangaSearchCache,
    normalizedSourceName: String,
    fallbackLanguage: String?,
    nowMillis: Long,
): Boolean =
    when (this) {
        is CompiledQueryNode.Empty -> true
        is CompiledQueryNode.And -> {
            for (i in children.indices) {
                if (!children[i].matchesCached(manga, cache, normalizedSourceName, fallbackLanguage, nowMillis)) {
                    return false
                }
            }
            true
        }
        is CompiledQueryNode.Or -> {
            for (i in children.indices) {
                if (children[i].matchesCached(manga, cache, normalizedSourceName, fallbackLanguage, nowMillis)) {
                    return true
                }
            }
            false
        }
        is CompiledQueryNode.Not ->
            !child.matchesCached(manga, cache, normalizedSourceName, fallbackLanguage, nowMillis)
        is CompiledQueryNode.General -> {
            val match =
                cache.normalizedTitle(manga).contains(normalizedValue, ignoreCase = true) ||
                    anyContains(cache.normalizedAltTitles(manga), normalizedValue) ||
                    (cache.normalizedAuthor(manga)?.contains(normalizedValue, ignoreCase = true) == true) ||
                    (cache.normalizedArtist(manga)?.contains(normalizedValue, ignoreCase = true) == true) ||
                    cache.normalizedNotes(manga).contains(normalizedValue, ignoreCase = true) ||
                    anyContains(cache.normalizedGenres(manga), normalizedValue) ||
                    (cache.normalizedSeriesType(manga)?.contains(normalizedValue, ignoreCase = true) == true) ||
                    normalizedSourceName.contains(normalizedValue, ignoreCase = true) ||
                    matchesExtraMetadataCached(manga, cache)
            if (negated) !match else match
        }
        is CompiledQueryNode.Field -> {
            val match =
                when (field) {
                    MangaField.GENRE ->
                        if (normalizedValue.isEmpty()) {
                            cache.normalizedGenres(manga).isEmpty()
                        } else {
                            anyContains(cache.normalizedGenres(manga), normalizedValue) ||
                                (cache.normalizedSeriesType(manga)?.contains(normalizedValue, ignoreCase = true) == true)
                        }
                    MangaField.SOURCE ->
                        if (normalizedValue.isEmpty()) {
                            normalizedSourceName.isEmpty()
                        } else {
                            normalizedSourceName.contains(normalizedValue, ignoreCase = true)
                        }
                    MangaField.SOURCE_ID -> parsedSourceId != null && parsedSourceId == manga.source
                    MangaField.SERIES_TYPE ->
                        normalizedValue.isNotEmpty() &&
                            (cache.normalizedSeriesType(manga)?.contains(normalizedValue, ignoreCase = true) == true)
                    MangaField.STATUS -> normalizedValue.isNotEmpty() && matchesNormalizedStatus(manga.status, normalizedValue)
                    MangaField.TITLE ->
                        if (normalizedValue.isEmpty()) {
                            manga.title.isEmpty()
                        } else {
                            cache.normalizedTitle(manga).contains(normalizedValue, ignoreCase = true) ||
                                anyContains(cache.normalizedAltTitles(manga), normalizedValue)
                        }
                    MangaField.ALT_TITLE ->
                        if (normalizedValue.isEmpty()) {
                            manga.altTitles.isEmpty()
                        } else {
                            anyContains(cache.normalizedAltTitles(manga), normalizedValue)
                        }
                    MangaField.AUTHOR ->
                        if (normalizedValue.isEmpty()) {
                            manga.author.isNullOrEmpty()
                        } else {
                            cache.normalizedAuthor(manga)?.contains(normalizedValue, ignoreCase = true) == true
                        }
                    MangaField.ARTIST ->
                        if (normalizedValue.isEmpty()) {
                            manga.artist.isNullOrEmpty()
                        } else {
                            cache.normalizedArtist(manga)?.contains(normalizedValue, ignoreCase = true) == true
                        }
                    MangaField.DESCRIPTION ->
                        if (normalizedValue.isEmpty()) {
                            manga.description.isNullOrEmpty()
                        } else {
                            cache.normalizedDescription(manga)?.contains(normalizedValue, ignoreCase = true) == true
                        }
                    MangaField.NOTES ->
                        if (normalizedValue.isEmpty()) {
                            manga.notes.isEmpty()
                        } else {
                            cache.normalizedNotes(manga).contains(normalizedValue, ignoreCase = true)
                        }
                    MangaField.LANGUAGE -> {
                        val fallback = if (manga.language.isNullOrBlank()) fallbackLanguage else null
                        if (normalizedValue.isEmpty()) {
                            !hasAnyLanguageTag(manga, fallback)
                        } else {
                            matchesMangaLanguages(manga, normalizedValue, exact = false, fallbackLanguage = fallback)
                        }
                    }
                }
            if (negated) !match else match
        }
        is CompiledQueryNode.Comparison -> matchesComparison(manga, nowMillis)
    }

private fun CompiledQueryNode.matchesItem(
    item: LibraryItem,
    nowMillis: Long,
): Boolean =
    when (this) {
        is CompiledQueryNode.Empty -> true
        is CompiledQueryNode.And -> {
            for (i in children.indices) {
                if (!children[i].matchesItem(item, nowMillis)) return false
            }
            true
        }
        is CompiledQueryNode.Or -> {
            for (i in children.indices) {
                if (children[i].matchesItem(item, nowMillis)) return true
            }
            false
        }
        is CompiledQueryNode.Not -> !child.matchesItem(item, nowMillis)
        is CompiledQueryNode.General -> matchesGeneralItem(item)
        is CompiledQueryNode.Field -> matchesFieldItem(item)
        is CompiledQueryNode.Comparison -> matchesComparison(item.manga, nowMillis)
    }

private fun CompiledQueryNode.matchesManga(
    manga: LibraryManga,
    fallbackLanguage: () -> String?,
    matchesGenre: (String) -> Boolean,
    matchesSource: (String) -> Boolean,
    sourceName: () -> String,
    matchesSeriesType: (String) -> Boolean,
    nowMillis: Long,
): Boolean =
    when (this) {
        is CompiledQueryNode.Empty -> true
        is CompiledQueryNode.And -> {
            for (i in children.indices) {
                if (!children[i].matchesManga(
                        manga,
                        fallbackLanguage,
                        matchesGenre,
                        matchesSource,
                        sourceName,
                        matchesSeriesType,
                        nowMillis,
                    )
                ) {
                    return false
                }
            }
            true
        }
        is CompiledQueryNode.Or -> {
            for (i in children.indices) {
                if (children[i].matchesManga(
                        manga,
                        fallbackLanguage,
                        matchesGenre,
                        matchesSource,
                        sourceName,
                        matchesSeriesType,
                        nowMillis,
                    )
                ) {
                    return true
                }
            }
            false
        }
        is CompiledQueryNode.Not ->
            !child.matchesManga(
                manga,
                fallbackLanguage,
                matchesGenre,
                matchesSource,
                sourceName,
                matchesSeriesType,
                nowMillis,
            )
        is CompiledQueryNode.General -> matchesGeneralManga(manga, matchesGenre, matchesSource)
        is CompiledQueryNode.Field ->
            matchesFieldManga(manga, fallbackLanguage, matchesGenre, matchesSource, sourceName, matchesSeriesType)
        is CompiledQueryNode.Comparison -> matchesComparison(manga, nowMillis)
    }

private fun CompiledQueryNode.General.matchesGeneralItem(item: LibraryItem): Boolean {
    val manga = item.manga
    val cache = item.searchCache
    val match =
        cache.normalizedTitle(manga).contains(normalizedValue, ignoreCase = true) ||
            anyContains(cache.normalizedAltTitles(manga), normalizedValue) ||
            (cache.normalizedAuthor(manga)?.contains(normalizedValue, ignoreCase = true) == true) ||
            (cache.normalizedArtist(manga)?.contains(normalizedValue, ignoreCase = true) == true) ||
            cache.normalizedNotes(manga).contains(normalizedValue, ignoreCase = true) ||
            item.matchesGenreOrType(normalizedValue) ||
            item.matchesSourceName(normalizedValue) ||
            matchesExtraMetadataCached(manga, cache)
    return if (negated) !match else match
}

private fun CompiledQueryNode.General.matchesGeneralManga(
    manga: Manga,
    matchesGenre: (String) -> Boolean,
    matchesSource: (String) -> Boolean,
): Boolean {
    val match =
        manga.title.toNormalized().contains(normalizedValue, ignoreCase = true) ||
            manga.altTitles.any { it.toNormalized().contains(normalizedValue, ignoreCase = true) } ||
            (manga.author?.toNormalized()?.contains(normalizedValue, ignoreCase = true) == true) ||
            (manga.artist?.toNormalized()?.contains(normalizedValue, ignoreCase = true) == true) ||
            manga.notes.toNormalized().contains(normalizedValue, ignoreCase = true) ||
            matchesGenre(normalizedValue) ||
            matchesSource(normalizedValue) ||
            matchesExtraMetadataCached(manga, null)
    return if (negated) !match else match
}

private fun CompiledQueryNode.General.matchesExtraMetadataCached(
    manga: Manga,
    cache: MangaSearchCache?,
): Boolean {
    if (normalizedValue.isEmpty()) return false

    when (prefixKind) {
        ExtraPrefixKind.ORIGINAL_LANGUAGE -> {
            val originalTag = manga.originalLanguage?.trim()?.takeIf(String::isNotEmpty)
            return if (suffix.isEmpty()) {
                originalTag == null
            } else {
                originalTag != null && matchesLanguageTag(originalTag, suffix, exact = false)
            }
        }
        ExtraPrefixKind.CONTENT_RATING -> {
            if (suffix.isEmpty()) {
                return manga.contentRating == null
            }
            if (matchesNormalizedContentRating(manga.contentRating, suffix, exact = false)) {
                return true
            }
        }
        ExtraPrefixKind.EXTRA_INFO -> {
            return if (suffix.isEmpty()) {
                manga.extraInfo.isEmpty()
            } else {
                matchesNormalizedExtraInfo(manga, cache, suffix)
            }
        }
        ExtraPrefixKind.CUSTOM_KEY -> {
            if (matchesExtraInfoKeyValue(manga, cache, prefix, suffix)) {
                return true
            }
        }
        ExtraPrefixKind.NONE -> Unit
    }

    if (prefixKind == ExtraPrefixKind.CONTENT_RATING &&
        suffix.isNotEmpty() &&
        matchesExtraInfoKeyValue(manga, cache, prefix, suffix)
    ) {
        return true
    }

    return matchesNormalizedExtraInfo(manga, cache, normalizedValue) ||
        (canMatchExactContentRating && matchesNormalizedContentRating(manga.contentRating, trimmedNormalized, exact = true)) ||
        matchesMangaLanguagesExact(manga, cache, normalizedLower)
}

internal fun GeneralQueryNode.matchesExtraMetadata(manga: Manga): Boolean =
    compileGeneral(this).matchesExtraMetadataCached(manga, null)

private fun computeLanguageSearchTerms(
    trimmed: String,
    defaultLocale: Locale,
): List<String> {
    if (trimmed.equals("all", ignoreCase = true) || trimmed.equals("other", ignoreCase = true)) {
        return listOf(trimmed)
    }
    val locale = Locale.forLanguageTag(trimmed.replace('_', '-'))
    return buildList {
        add(trimmed)
        locale.language.takeIf(String::isNotBlank)?.let(::add)
        locale.getDisplayLanguage(Locale.ENGLISH).takeIf(String::isNotBlank)?.let(::add)
        locale.getDisplayName(Locale.ENGLISH).takeIf(String::isNotBlank)?.let(::add)
        locale.getDisplayLanguage(locale).takeIf(String::isNotBlank)?.let(::add)
        locale.getDisplayName(locale).takeIf(String::isNotBlank)?.let(::add)
        locale.getDisplayLanguage(defaultLocale).takeIf(String::isNotBlank)?.let(::add)
        locale.getDisplayName(defaultLocale).takeIf(String::isNotBlank)?.let(::add)
    }.distinct()
}

@Volatile
private var lastLocaleBucket: Pair<Locale, ConcurrentHashMap<String, LanguageTermsEntry>>? = null

private fun languageBucketFor(defaultLocale: Locale): ConcurrentHashMap<String, LanguageTermsEntry> {
    val cached = lastLocaleBucket
    if (cached != null && (cached.first === defaultLocale || cached.first == defaultLocale)) {
        return cached.second
    }
    if (languageTermsCache.size >= MAX_LOCALE_CACHE_BUCKETS && !languageTermsCache.containsKey(defaultLocale)) {
        languageTermsCache.clear()
    }
    val bucket = languageTermsCache.computeIfAbsent(defaultLocale) { ConcurrentHashMap() }
    lastLocaleBucket = defaultLocale to bucket
    return bucket
}

private fun cachedLanguageTerms(tag: String): LanguageTermsEntry? {
    val trimmed = tag.trim()
    if (trimmed.isEmpty()) return null
    val defaultLocale = Locale.getDefault()
    val byTag = languageBucketFor(defaultLocale)
    byTag[trimmed]?.let { return it }
    val raw = computeLanguageSearchTerms(trimmed, defaultLocale)
    val normalized = raw.map { it.toNormalized() }
    val lowerSet = HashSet<String>(normalized.size * 2)
    for (i in normalized.indices) {
        lowerSet.add(normalized[i].lowercase(Locale.ROOT))
    }
    val entry = LanguageTermsEntry(raw = raw, normalized = normalized, normalizedLowerSet = lowerSet)
    if (byTag.size >= MAX_LANGUAGE_CACHE_ENTRIES) {
        byTag.clear()
    }
    byTag.putIfAbsent(trimmed, entry)
    return entry
}

internal fun languageSearchTerms(tag: String): List<String> =
    cachedLanguageTerms(tag)?.raw ?: emptyList()

internal fun contentRatingSearchTerms(rating: SManga.ContentRating?): List<String> =
    when (rating) {
        SManga.ContentRating.Everyone -> listOf("everyone", "safe")
        SManga.ContentRating.Teen -> listOf("teen")
        SManga.ContentRating.Mature -> listOf("mature")
        SManga.ContentRating.Adults -> listOf("adults", "adult", "nsfw")
        null -> emptyList()
    }

private fun matchesNormalizedContentRating(
    rating: SManga.ContentRating?,
    normalizedTrimmedQuery: String,
    exact: Boolean,
): Boolean {
    if (rating == null || normalizedTrimmedQuery.isEmpty()) return false
    val terms = contentRatingSearchTerms(rating)
    return if (exact) {
        terms.any { it.equals(normalizedTrimmedQuery, ignoreCase = true) }
    } else {
        terms.any { it.contains(normalizedTrimmedQuery, ignoreCase = true) }
    }
}

internal fun matchesContentRating(
    rating: SManga.ContentRating?,
    query: String,
    exact: Boolean = true,
): Boolean = matchesNormalizedContentRating(rating, query.toNormalized().trim(), exact)

private fun matchesNormalizedExtraInfo(
    manga: Manga,
    cache: MangaSearchCache?,
    normalizedQuery: String,
): Boolean {
    if (normalizedQuery.isEmpty()) return false
    if (cache != null) {
        val entries = cache.normalizedExtraInfo(manga)
        for (i in entries.indices) {
            val (k, v) = entries[i]
            if (k.contains(normalizedQuery, ignoreCase = true) || v.contains(normalizedQuery, ignoreCase = true)) {
                return true
            }
        }
        return false
    }
    val extraInfo = manga.extraInfo
    if (extraInfo.isEmpty()) return false
    for (i in extraInfo.indices) {
        val info = extraInfo[i]
        if (info.label.toNormalized().contains(normalizedQuery, ignoreCase = true) ||
            info.value.toNormalized().contains(normalizedQuery, ignoreCase = true)
        ) {
            return true
        }
    }
    return false
}

private fun matchesExtraInfoKeyValue(
    manga: Manga,
    cache: MangaSearchCache?,
    prefix: String,
    suffix: String,
): Boolean {
    if (suffix.isEmpty()) return false
    if (cache != null) {
        val entries = cache.normalizedExtraInfo(manga)
        for (i in entries.indices) {
            val (k, v) = entries[i]
            if (k.contains(prefix, ignoreCase = true) && v.contains(suffix, ignoreCase = true)) {
                return true
            }
        }
        return false
    }
    val extraInfo = manga.extraInfo
    for (i in extraInfo.indices) {
        val info = extraInfo[i]
        if (info.label.toNormalized().contains(prefix, ignoreCase = true) &&
            info.value.toNormalized().contains(suffix, ignoreCase = true)
        ) {
            return true
        }
    }
    return false
}

internal fun matchesExtraInfo(
    extraInfo: List<SManga.ExtraInfo>,
    query: String,
): Boolean {
    val normalizedQuery = query.toNormalized()
    if (extraInfo.isEmpty() || normalizedQuery.isEmpty()) return false
    return extraInfo.any { info ->
        info.label.toNormalized().contains(normalizedQuery, ignoreCase = true) ||
            info.value.toNormalized().contains(normalizedQuery, ignoreCase = true)
    }
}

private fun matchesLanguageTag(
    tag: String,
    normalizedQuery: String,
    exact: Boolean,
): Boolean {
    val entry = cachedLanguageTerms(tag) ?: return false
    if (exact) {
        return entry.normalizedLowerSet.contains(normalizedQuery.lowercase(Locale.ROOT))
    }
    val terms = entry.normalized
    for (i in terms.indices) {
        if (terms[i].contains(normalizedQuery, ignoreCase = true)) return true
    }
    return false
}

private fun matchesMangaLanguagesExact(
    manga: Manga,
    cache: MangaSearchCache?,
    normalizedLowerQuery: String,
): Boolean {
    val rawPrimary = manga.language
    val rawOrig = manga.originalLanguage
    if (rawPrimary == null && rawOrig == null) return false
    if (cache != null) {
        val locale = Locale.getDefault()
        if (rawPrimary != null) {
            val entry = resolveCachedPrimaryLang(cache, rawPrimary, locale)
            if (entry != null && entry.normalizedLowerSet.contains(normalizedLowerQuery)) return true
        }
        if (rawOrig != null && rawOrig != rawPrimary) {
            val entry = resolveCachedOrigLang(cache, rawOrig, locale)
            if (entry != null && entry.normalizedLowerSet.contains(normalizedLowerQuery)) return true
        }
        return false
    }
    val primary = rawPrimary?.trim()?.takeIf(String::isNotBlank)
    val original = rawOrig?.trim()?.takeIf(String::isNotBlank)
    if (primary != null) {
        val entry = cachedLanguageTerms(primary)
        if (entry != null && entry.normalizedLowerSet.contains(normalizedLowerQuery)) return true
    }
    if (original != null && original != primary) {
        val entry = cachedLanguageTerms(original)
        if (entry != null && entry.normalizedLowerSet.contains(normalizedLowerQuery)) return true
    }
    return false
}

private fun resolveCachedPrimaryLang(
    cache: MangaSearchCache,
    rawTag: String,
    locale: Locale,
): LanguageTermsEntry? {
    val cached = cache.primaryLangTerms as? LanguageTermsEntry
    val snap = cache.primaryLangSnap
    if (snap != null && snap.rawGenre === rawTag && (snap.locale === locale || snap.locale == locale)) {
        return cached
    }
    val resolved = cachedLanguageTerms(rawTag)
    cache.primaryLangTerms = resolved
    cache.primaryLangSnap = MangaSearchCache.SeriesTypeSnapshot(rawTag, locale, null)
    return resolved
}

private fun resolveCachedOrigLang(
    cache: MangaSearchCache,
    rawTag: String,
    locale: Locale,
): LanguageTermsEntry? {
    val cached = cache.origLangTerms as? LanguageTermsEntry
    val snap = cache.origLangSnap
    if (snap != null && snap.rawGenre === rawTag && (snap.locale === locale || snap.locale == locale)) {
        return cached
    }
    val resolved = cachedLanguageTerms(rawTag)
    cache.origLangTerms = resolved
    cache.origLangSnap = MangaSearchCache.SeriesTypeSnapshot(rawTag, locale, null)
    return resolved
}

private fun matchesMangaLanguages(
    manga: Manga,
    normalizedQuery: String,
    exact: Boolean,
    fallbackLanguage: String? = null,
): Boolean {
    val primary =
        manga.language?.trim()?.takeIf(String::isNotBlank)
            ?: fallbackLanguage?.trim()?.takeIf(String::isNotBlank)
    val original = manga.originalLanguage?.trim()?.takeIf(String::isNotBlank)
    if (primary != null && matchesLanguageTag(primary, normalizedQuery, exact)) return true
    if (original != null && original != primary && matchesLanguageTag(original, normalizedQuery, exact)) return true
    return false
}

private fun hasAnyLanguageTag(
    manga: Manga,
    fallbackLanguage: String? = null,
): Boolean {
    if (!manga.language.isNullOrBlank()) return true
    if (!fallbackLanguage.isNullOrBlank()) return true
    return !manga.originalLanguage.isNullOrBlank()
}

private fun anyContains(
    list: List<String>,
    query: String,
): Boolean {
    for (i in list.indices) {
        if (list[i].contains(query, ignoreCase = true)) return true
    }
    return false
}

internal fun GeneralQueryNode.matchesGeneralField(
    field: MangaField,
    manga: Manga,
    matchesGenre: (String) -> Boolean = { false },
    matchesSource: (String) -> Boolean = { false },
): Boolean =
    when (field) {
        MangaField.TITLE ->
            manga.title.toNormalized().contains(value, ignoreCase = true) ||
                manga.altTitles.any { it.toNormalized().contains(value, ignoreCase = true) }
        MangaField.AUTHOR -> manga.author?.toNormalized()?.contains(value, ignoreCase = true) ?: false
        MangaField.ARTIST -> manga.artist?.toNormalized()?.contains(value, ignoreCase = true) ?: false
        MangaField.NOTES -> manga.notes.toNormalized().contains(value, ignoreCase = true)
        MangaField.GENRE -> matchesGenre(value)
        MangaField.SOURCE -> matchesSource(value)

        // field-only queries; unreachable; added here to make `when` exhaustive
        MangaField.ALT_TITLE,
        MangaField.DESCRIPTION,
        MangaField.LANGUAGE,
        MangaField.SOURCE_ID,
        MangaField.SERIES_TYPE,
        MangaField.STATUS,
        -> error("How did we get here?")
    }

private fun FieldQueryNode.containsNormalized(text: String?): Boolean =
    text?.toNormalized()?.contains(value, ignoreCase = true) ?: false

internal fun FieldQueryNode.matchesTitle(manga: Manga): Boolean {
    val match =
        if (value.isEmpty()) {
            manga.title.isEmpty()
        } else {
            containsNormalized(manga.title) || manga.altTitles.any { containsNormalized(it) }
        }
    return if (negated) !match else match
}

internal fun FieldQueryNode.matchesAltTitle(manga: Manga): Boolean {
    val match =
        if (value.isEmpty()) {
            manga.altTitles.isEmpty()
        } else {
            manga.altTitles.any { containsNormalized(it) }
        }
    return if (negated) !match else match
}

internal fun FieldQueryNode.matchesText(text: String?): Boolean {
    val match =
        if (value.isEmpty()) {
            text.isNullOrEmpty()
        } else {
            text?.toNormalized()?.contains(value, ignoreCase = true) ?: false
        }
    return if (negated) !match else match
}

internal fun FieldQueryNode.matchesLanguage(
    manga: Manga,
    fallbackLanguage: String? = null,
): Boolean {
    val match =
        if (value.isEmpty()) {
            !hasAnyLanguageTag(manga, fallbackLanguage)
        } else {
            matchesMangaLanguages(manga, value.toNormalized(), exact = false, fallbackLanguage = fallbackLanguage)
        }
    return if (negated) !match else match
}

private fun CompiledQueryNode.Field.matchesFieldItem(item: LibraryItem): Boolean {
    val manga = item.manga
    val cache = item.searchCache
    val match =
        when (field) {
            MangaField.GENRE ->
                if (normalizedValue.isEmpty()) {
                    cache.normalizedGenres(manga).isEmpty()
                } else {
                    item.matchesGenreOrType(normalizedValue)
                }
            MangaField.SOURCE ->
                if (normalizedValue.isEmpty()) {
                    item.sourceName.isEmpty()
                } else {
                    item.matchesSourceName(normalizedValue)
                }
            MangaField.SOURCE_ID -> parsedSourceId != null && parsedSourceId == manga.source
            MangaField.SERIES_TYPE -> normalizedValue.isNotEmpty() && item.matchesSeriesType(normalizedValue)
            MangaField.STATUS -> normalizedValue.isNotEmpty() && matchesNormalizedStatus(manga.status, normalizedValue)
            MangaField.TITLE ->
                if (normalizedValue.isEmpty()) {
                    manga.title.isEmpty()
                } else {
                    cache.normalizedTitle(manga).contains(normalizedValue, ignoreCase = true) ||
                        anyContains(cache.normalizedAltTitles(manga), normalizedValue)
                }
            MangaField.ALT_TITLE ->
                if (normalizedValue.isEmpty()) {
                    manga.altTitles.isEmpty()
                } else {
                    anyContains(cache.normalizedAltTitles(manga), normalizedValue)
                }
            MangaField.AUTHOR ->
                if (normalizedValue.isEmpty()) {
                    manga.author.isNullOrEmpty()
                } else {
                    cache.normalizedAuthor(manga)?.contains(normalizedValue, ignoreCase = true) == true
                }
            MangaField.ARTIST ->
                if (normalizedValue.isEmpty()) {
                    manga.artist.isNullOrEmpty()
                } else {
                    cache.normalizedArtist(manga)?.contains(normalizedValue, ignoreCase = true) == true
                }
            MangaField.DESCRIPTION ->
                if (normalizedValue.isEmpty()) {
                    manga.description.isNullOrEmpty()
                } else {
                    cache.normalizedDescription(manga)?.contains(normalizedValue, ignoreCase = true) == true
                }
            MangaField.NOTES ->
                if (normalizedValue.isEmpty()) {
                    manga.notes.isEmpty()
                } else {
                    cache.normalizedNotes(manga).contains(normalizedValue, ignoreCase = true)
                }
            MangaField.LANGUAGE -> {
                val fallback = if (manga.language.isNullOrBlank()) item.searchLanguage() else null
                if (normalizedValue.isEmpty()) {
                    !hasAnyLanguageTag(manga, fallback)
                } else {
                    matchesMangaLanguages(manga, normalizedValue, exact = false, fallbackLanguage = fallback)
                }
            }
        }
    return if (negated) !match else match
}

private fun CompiledQueryNode.Field.matchesFieldManga(
    manga: Manga,
    fallbackLanguage: () -> String?,
    matchesGenre: (String) -> Boolean,
    matchesSource: (String) -> Boolean,
    sourceName: () -> String,
    matchesSeriesType: (String) -> Boolean,
): Boolean {
    val match =
        when (field) {
            MangaField.GENRE ->
                if (normalizedValue.isEmpty()) {
                    manga.genres.isEmpty()
                } else {
                    matchesGenre(normalizedValue)
                }
            MangaField.SOURCE ->
                if (normalizedValue.isEmpty()) {
                    sourceName().isEmpty()
                } else {
                    matchesSource(normalizedValue)
                }
            MangaField.SOURCE_ID -> parsedSourceId != null && parsedSourceId == manga.source
            MangaField.SERIES_TYPE -> normalizedValue.isNotEmpty() && matchesSeriesType(normalizedValue)
            MangaField.STATUS -> normalizedValue.isNotEmpty() && matchesNormalizedStatus(manga.status, normalizedValue)
            MangaField.TITLE ->
                if (normalizedValue.isEmpty()) {
                    manga.title.isEmpty()
                } else {
                    manga.title.toNormalized().contains(normalizedValue, ignoreCase = true) ||
                        manga.altTitles.any { it.toNormalized().contains(normalizedValue, ignoreCase = true) }
                }
            MangaField.ALT_TITLE ->
                if (normalizedValue.isEmpty()) {
                    manga.altTitles.isEmpty()
                } else {
                    manga.altTitles.any { it.toNormalized().contains(normalizedValue, ignoreCase = true) }
                }
            MangaField.AUTHOR ->
                if (normalizedValue.isEmpty()) {
                    manga.author.isNullOrEmpty()
                } else {
                    manga.author?.toNormalized()?.contains(normalizedValue, ignoreCase = true) == true
                }
            MangaField.ARTIST ->
                if (normalizedValue.isEmpty()) {
                    manga.artist.isNullOrEmpty()
                } else {
                    manga.artist?.toNormalized()?.contains(normalizedValue, ignoreCase = true) == true
                }
            MangaField.DESCRIPTION ->
                if (normalizedValue.isEmpty()) {
                    manga.description.isNullOrEmpty()
                } else {
                    manga.description?.toNormalized()?.contains(normalizedValue, ignoreCase = true) == true
                }
            MangaField.NOTES ->
                if (normalizedValue.isEmpty()) {
                    manga.notes.isEmpty()
                } else {
                    manga.notes.toNormalized().contains(normalizedValue, ignoreCase = true)
                }
            MangaField.LANGUAGE -> {
                val fallback = if (manga.language.isNullOrBlank()) fallbackLanguage() else null
                if (normalizedValue.isEmpty()) {
                    !hasAnyLanguageTag(manga, fallback)
                } else {
                    matchesMangaLanguages(manga, normalizedValue, exact = false, fallbackLanguage = fallback)
                }
            }
        }
    return if (negated) !match else match
}

private fun matchesNormalizedStatus(
    status: Int,
    normalizedQuery: String,
): Boolean {
    val label =
        when (status) {
            SManga.ONGOING -> "ongoing"
            SManga.COMPLETED -> "completed"
            SManga.LICENSED -> "licensed"
            SManga.PUBLISHING_FINISHED -> "publishing finished"
            SManga.CANCELLED -> "cancelled"
            SManga.ON_HIATUS -> "on hiatus"
            SManga.DROPPED -> "dropped"
            SManga.UPCOMING -> "upcoming"
            else -> "unknown"
        }
    return label.contains(normalizedQuery, ignoreCase = true)
}

internal fun matchesStatus(
    status: Int,
    query: String,
): Boolean = matchesNormalizedStatus(status, query.toNormalized())

private fun CompiledQueryNode.Comparison.matchesComparison(
    manga: LibraryManga,
    nowMillis: Long,
): Boolean {
    val match =
        when (field) {
            ComparisonField.ID -> manga.id?.let { id -> longValue?.let { comparator.apply(id, it) } }

            ComparisonField.DATE_ADDED -> matchDate(manga.date_added, ZoneId.systemDefault())

            ComparisonField.UNREAD -> intValue?.let { comparator.apply(manga.unread, it) }

            ComparisonField.READ -> intValue?.let { comparator.apply(manga.read, it) }

            ComparisonField.TOTAL -> intValue?.let { comparator.apply(manga.totalChapters, it) }

            ComparisonField.SCORE ->
                floatValue?.let {
                    if (comparator == Comparator.EQ) {
                        comparator.apply(manga.score, it)
                    } else {
                        manga.score > 0 && comparator.apply(manga.score, it)
                    }
                }

            ComparisonField.FETCH_INTERVAL -> intValue?.let { comparator.apply(manga.fetch_interval, it) }

            ComparisonField.NEXT_UPDATE ->
                if (manga.next_update <= 0L) {
                    false
                } else {
                    matchNextUpdate(manga.next_update, nowMillis, ZoneId.systemDefault())
                }
        } ?: false

    return if (negated) !match else match
}
