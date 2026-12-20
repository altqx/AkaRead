package eu.kanade.tachiyomi.util.manga

import eu.kanade.tachiyomi.data.database.DatabaseHelper
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.data.database.models.MangaImpl
import eu.kanade.tachiyomi.source.SourceManager
import java.util.Locale

data class DuplicateLibraryManga(
    val manga: Manga,
    val sourceName: String,
    val chapterCount: Int,
    val unreadCount: Int,
    val isStubSource: Boolean = false,
)

internal fun Manga.rawTitle(): String = (this as? MangaImpl)?.ogTitle ?: title

fun matchDuplicateLibraryMangas(
    target: Manga,
    candidates: List<Manga>,
): List<Manga> {
    val normalizedTarget = target.rawTitle().trim().lowercase(Locale.ROOT)
    if (normalizedTarget.isEmpty()) return emptyList()

    return candidates
        .asSequence()
        .filter { candidate ->
            candidate.favorite &&
                (target.id == null || candidate.id != target.id) &&
                candidate.rawTitle().trim().lowercase(Locale.ROOT) == normalizedTarget
        }.sortedWith(compareBy({ it.source }, { it.id ?: Long.MAX_VALUE }))
        .toList()
}

fun DatabaseHelper.getDuplicateLibraryMangaItems(
    manga: Manga,
    sourceManager: SourceManager,
): List<DuplicateLibraryManga> {
    val matches =
        matchDuplicateLibraryMangas(
            target = manga,
            candidates = getDuplicateLibraryMangas(manga).executeAsBlocking(),
        )
    if (matches.isEmpty()) return emptyList()

    val chaptersByMangaId =
        getChapters(matches.mapNotNull { it.id }.distinct())
            .executeAsBlocking()
            .groupBy { it.manga_id }

    return matches.map { duplicate ->
        val chapters = chaptersByMangaId[duplicate.id].orEmpty()
        val source = sourceManager.getOrStub(duplicate.source)
        DuplicateLibraryManga(
            manga = duplicate,
            sourceName = source.name,
            chapterCount = chapters.size,
            unreadCount = chapters.count { !it.read },
            isStubSource = source is SourceManager.StubSource,
        )
    }
}

/**
 * Ids of the [mangas] that share a title with a library entry from a *different* source, i.e. the
 * ones browse should badge as already being in the library under another extension.
 */
fun DatabaseHelper.duplicateLibraryMangaIds(mangas: List<Manga>): Set<Long> {
    val candidates = mangas.filterNot { it.favorite }
    if (candidates.isEmpty()) return emptySet()

    val sourcesByTitle =
        getDuplicateLibraryMangas(candidates)
            .executeAsBlocking()
            .groupBy({ it.title.lowercase() }, { it.source })
    if (sourcesByTitle.isEmpty()) return emptySet()

    return candidates
        .filter { manga ->
            sourcesByTitle[manga.title.lowercase()]?.any { it != manga.source } == true
        }.mapNotNull { it.id }
        .toSet()
}
