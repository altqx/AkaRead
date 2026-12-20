package app.akaread.ui.library.search

import app.akaread.data.database.models.Manga
import eu.kanade.tachiyomi.source.model.SManga
import app.akaread.ui.library.LibraryItem
import app.akaread.util.lang.toNormalized
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

fun QueryNode.matches(item: LibraryItem): Boolean =
    when (this) {
        is AndNode -> children.all { it.matches(item) }
        is OrNode -> children.any { it.matches(item) }
        is NotNode -> !child.matches(item)
        is EmptyQueryNode -> true
        is GeneralQueryNode -> matches(item)
        is FieldQueryNode -> matches(item)
        is ComparisonQueryNode -> matches(item)
    }

private fun GeneralQueryNode.matches(item: LibraryItem): Boolean {
    val manga = item.manga

    val match =
        MangaField.entries.any { field ->
            if (field.fieldOnly) return@any false

            matchesGeneralField(field, manga, item::matchesGenreOrType, item::matchesSourceName)
        }
    return if (negated) !match else match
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

private fun FieldQueryNode.matches(item: LibraryItem): Boolean {
    val manga = item.manga

    return when (field) {
        MangaField.GENRE -> {
            val match =
                if (value.isEmpty()) {
                    manga.genres.isEmpty()
                } else {
                    item.matchesGenreOrType(value)
                }
            if (negated) !match else match
        }

        MangaField.SOURCE -> {
            val match =
                if (value.isEmpty()) {
                    item.sourceName.isEmpty()
                } else {
                    item.matchesSourceName(value)
                }
            if (negated) !match else match
        }

        MangaField.SOURCE_ID -> {
            val match = value.toLongOrNull()?.let { it == manga.source } ?: false
            if (negated) !match else match
        }

        MangaField.SERIES_TYPE -> {
            val match = value.isNotEmpty() && item.matchesSeriesType(value)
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
        MangaField.LANGUAGE -> matchesText(item.searchLanguage())
    }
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

private fun ComparisonQueryNode.matches(item: LibraryItem): Boolean {
    val manga = item.manga

    fun compareDates(
        timestamp: Long,
        value: String,
    ): Boolean? {
        val inputDate = runCatching { LocalDate.parse(value) }.getOrNull() ?: return null
        val mangaDate = Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).toLocalDate()
        return queryComparator.apply(mangaDate, inputDate)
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
                    compareDates(manga.next_update, value)
                }
        } ?: false

    return if (negated) !match else match
}
