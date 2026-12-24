package app.akaread.ui.library.search

import app.akaread.data.database.models.LibraryManga
import app.akaread.data.database.models.Manga
import app.akaread.ui.library.LibraryItem
import app.akaread.util.lang.toNormalized
import eu.kanade.tachiyomi.source.model.SManga
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale

private val ORIGINAL_LANGUAGE_PREFIXES =
    setOf("origlang", "orig_lang", "originallanguage", "original_language")
private val CONTENT_RATING_PREFIXES =
    setOf("rating", "contentrating", "content_rating", "content")
private val EXTRA_INFO_PREFIXES =
    setOf("info", "extrainfo", "extra")

fun QueryNode.matches(
    item: LibraryItem,
    nowMillis: Long = System.currentTimeMillis(),
): Boolean =
    matches(
        manga = item.manga,
        fallbackLanguage = item::searchLanguage,
        matchesGenre = item::matchesGenreOrType,
        matchesSource = item::matchesSourceName,
        sourceName = { item.sourceName },
        matchesSeriesType = item::matchesSeriesType,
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
    when (this) {
        is AndNode ->
            children.all {
                it.matches(manga, fallbackLanguage, matchesGenre, matchesSource, sourceName, matchesSeriesType, nowMillis)
            }
        is OrNode ->
            children.any {
                it.matches(manga, fallbackLanguage, matchesGenre, matchesSource, sourceName, matchesSeriesType, nowMillis)
            }
        is NotNode ->
            !child.matches(manga, fallbackLanguage, matchesGenre, matchesSource, sourceName, matchesSeriesType, nowMillis)
        is EmptyQueryNode -> true
        is GeneralQueryNode -> matches(manga, matchesGenre, matchesSource)
        is FieldQueryNode -> matchesField(manga, fallbackLanguage, matchesGenre, matchesSource, sourceName, matchesSeriesType)
        is ComparisonQueryNode -> matches(manga, nowMillis)
    }

private fun GeneralQueryNode.matches(
    manga: Manga,
    matchesGenre: (String) -> Boolean,
    matchesSource: (String) -> Boolean,
): Boolean {
    val match =
        MangaField.entries.any { field ->
            if (field.fieldOnly) return@any false

            matchesGeneralField(field, manga, matchesGenre, matchesSource)
        } || matchesExtraMetadata(manga)
    return if (negated) !match else match
}

internal fun GeneralQueryNode.matchesExtraMetadata(manga: Manga): Boolean {
    val normalizedQuery = value.toNormalized()
    if (normalizedQuery.isEmpty()) return false

    val colonIndex = normalizedQuery.indexOf(':')
    if (colonIndex > 0) {
        val prefix = normalizedQuery.substring(0, colonIndex).trim().lowercase(Locale.ROOT)
        val suffix = normalizedQuery.substring(colonIndex + 1).trim()
        when (prefix) {
            in ORIGINAL_LANGUAGE_PREFIXES -> {
                val originalTag = manga.originalLanguage?.trim()?.takeIf(String::isNotEmpty)
                return if (suffix.isEmpty()) {
                    originalTag == null
                } else {
                    originalTag != null && matchesLanguageTag(originalTag, suffix, exact = false)
                }
            }
            in CONTENT_RATING_PREFIXES -> {
                if (suffix.isEmpty()) {
                    return manga.contentRating == null
                }
                if (matchesContentRating(manga.contentRating, suffix, exact = false)) {
                    return true
                }
            }
            in EXTRA_INFO_PREFIXES -> {
                return if (suffix.isEmpty()) {
                    manga.extraInfo.isEmpty()
                } else {
                    matchesExtraInfo(manga.extraInfo, suffix)
                }
            }
        }
        if (suffix.isNotEmpty() &&
            manga.extraInfo.any { info ->
                info.key.toNormalized().contains(prefix, ignoreCase = true) &&
                    info.value.toNormalized().contains(suffix, ignoreCase = true)
            }
        ) {
            return true
        }
    }

    return matchesExtraInfo(manga.extraInfo, normalizedQuery) ||
        matchesContentRating(manga.contentRating, normalizedQuery, exact = true) ||
        matchesMangaLanguages(manga, normalizedQuery, exact = true)
}

internal fun languageSearchTerms(tag: String): List<String> {
    val trimmed = tag.trim()
    if (trimmed.isEmpty()) return emptyList()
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
        locale.getDisplayLanguage(Locale.getDefault()).takeIf(String::isNotBlank)?.let(::add)
        locale.getDisplayName(Locale.getDefault()).takeIf(String::isNotBlank)?.let(::add)
    }.distinct()
}

internal fun contentRatingSearchTerms(rating: SManga.ContentRating?): List<String> =
    when (rating) {
        SManga.ContentRating.SAFE -> listOf("safe")
        SManga.ContentRating.SUGGESTIVE -> listOf("suggestive")
        SManga.ContentRating.EROTICA -> listOf("erotica", "nsfw")
        SManga.ContentRating.PORNOGRAPHIC -> listOf("pornographic", "nsfw")
        null -> emptyList()
    }

internal fun matchesContentRating(
    rating: SManga.ContentRating?,
    query: String,
    exact: Boolean = true,
): Boolean {
    val normalizedQuery = query.toNormalized().trim()
    if (normalizedQuery.isEmpty()) return false
    val terms = contentRatingSearchTerms(rating)
    return if (exact) {
        terms.any { it.equals(normalizedQuery, ignoreCase = true) }
    } else {
        terms.any { it.contains(normalizedQuery, ignoreCase = true) }
    }
}

internal fun matchesExtraInfo(
    extraInfo: List<SManga.ExtraInfo>,
    query: String,
): Boolean {
    val normalizedQuery = query.toNormalized()
    if (extraInfo.isEmpty() || normalizedQuery.isEmpty()) return false
    return extraInfo.any { info ->
        info.key.toNormalized().contains(normalizedQuery, ignoreCase = true) ||
            info.value.toNormalized().contains(normalizedQuery, ignoreCase = true)
    }
}

private fun matchesLanguageTag(
    tag: String,
    normalizedQuery: String,
    exact: Boolean,
): Boolean {
    val terms = languageSearchTerms(tag)
    return if (exact) {
        terms.any { it.toNormalized().equals(normalizedQuery, ignoreCase = true) }
    } else {
        terms.any { it.toNormalized().contains(normalizedQuery, ignoreCase = true) }
    }
}

private fun mangaLanguageTags(
    manga: Manga,
    fallbackLanguage: String? = null,
): List<String> =
    listOfNotNull(
        manga.language?.trim()?.takeIf(String::isNotBlank) ?: fallbackLanguage?.trim()?.takeIf(String::isNotBlank),
        manga.originalLanguage?.trim()?.takeIf(String::isNotBlank),
    ).distinct()

private fun matchesMangaLanguages(
    manga: Manga,
    normalizedQuery: String,
    exact: Boolean,
): Boolean =
    mangaLanguageTags(manga).any { tag ->
        matchesLanguageTag(tag, normalizedQuery, exact)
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
    val tags = mangaLanguageTags(manga, fallbackLanguage)
    val match =
        if (value.isEmpty()) {
            tags.isEmpty()
        } else {
            val normalizedQuery = value.toNormalized()
            tags.any { tag -> matchesLanguageTag(tag, normalizedQuery, exact = false) }
        }
    return if (negated) !match else match
}

private fun FieldQueryNode.matchesField(
    manga: Manga,
    fallbackLanguage: () -> String?,
    matchesGenre: (String) -> Boolean,
    matchesSource: (String) -> Boolean,
    sourceName: () -> String,
    matchesSeriesType: (String) -> Boolean,
): Boolean =
    when (field) {
        MangaField.GENRE -> {
            val match =
                if (value.isEmpty()) {
                    manga.genres.isEmpty()
                } else {
                    matchesGenre(value)
                }
            if (negated) !match else match
        }

        MangaField.SOURCE -> {
            val match =
                if (value.isEmpty()) {
                    sourceName().isEmpty()
                } else {
                    matchesSource(value)
                }
            if (negated) !match else match
        }

        MangaField.SOURCE_ID -> {
            val match = value.toLongOrNull()?.let { it == manga.source } ?: false
            if (negated) !match else match
        }

        MangaField.SERIES_TYPE -> {
            val match = value.isNotEmpty() && matchesSeriesType(value)
            if (negated) !match else match
        }

        MangaField.STATUS -> {
            val match = value.isNotEmpty() && matchesStatus(manga.status, value)
            if (negated) !match else match
        }

        MangaField.TITLE -> matchesTitle(manga)
        MangaField.ALT_TITLE -> matchesAltTitle(manga)
        MangaField.AUTHOR -> matchesText(manga.author)
        MangaField.ARTIST -> matchesText(manga.artist)
        MangaField.DESCRIPTION -> matchesText(manga.description)
        MangaField.NOTES -> matchesText(manga.notes)
        MangaField.LANGUAGE -> matchesLanguage(manga, fallbackLanguage())
    }

internal fun matchesStatus(
    status: Int,
    query: String,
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
    return label.contains(query.toNormalized(), ignoreCase = true)
}

private fun ComparisonQueryNode.matches(
    manga: LibraryManga,
    nowMillis: Long,
): Boolean {
    val zoneId = ZoneId.systemDefault()

    fun compareDates(
        timestamp: Long,
        value: String,
    ): Boolean? {
        val inputDate = runCatching { LocalDate.parse(value) }.getOrNull() ?: return null
        val mangaDate = Instant.ofEpochMilli(timestamp).atZone(zoneId).toLocalDate()
        return queryComparator.apply(mangaDate, inputDate)
    }

    fun compareNextUpdate(
        timestamp: Long,
        value: String,
    ): Boolean? {
        val relativeDays = value.toLongOrNull()
        if (relativeDays != null) {
            val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
            val targetDate = Instant.ofEpochMilli(timestamp).atZone(zoneId).toLocalDate()
            val daysUntil = ChronoUnit.DAYS.between(today, targetDate)
            return queryComparator.apply(daysUntil, relativeDays)
        }
        return compareDates(timestamp, value)
    }

    val match =
        when (field) {
            ComparisonField.ID -> manga.id?.let { id -> value.toLongOrNull()?.let { queryComparator.apply(id, it) } }

            ComparisonField.DATE_ADDED -> compareDates(manga.date_added, value)

            ComparisonField.UNREAD -> value.toIntOrNull()?.let { queryComparator.apply(manga.unread, it) }

            ComparisonField.READ -> value.toIntOrNull()?.let { queryComparator.apply(manga.read, it) }

            ComparisonField.TOTAL -> value.toIntOrNull()?.let { queryComparator.apply(manga.totalChapters, it) }

            ComparisonField.SCORE ->
                value.toFloatOrNull()?.let {
                    // A score of 0 means "no score data" (untracked, or tracked but unrated),
                    // not "rated 0" - exclude it from more-than/less-than matches so those
                    // manga don't leak in, but still allow an explicit `score=0` to find them.
                    if (queryComparator == Comparator.EQ) {
                        queryComparator.apply(manga.score, it)
                    } else {
                        manga.score > 0 && queryComparator.apply(manga.score, it)
                    }
                }

            ComparisonField.FETCH_INTERVAL -> value.toIntOrNull()?.let { queryComparator.apply(manga.fetch_interval, it) }

            ComparisonField.NEXT_UPDATE ->
                if (manga.next_update <= 0L) {
                    false
                } else {
                    compareNextUpdate(manga.next_update, value)
                }
        } ?: false

    return if (negated) !match else match
}
