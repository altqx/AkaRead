package app.akaread.util.chapter

import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.Manga
import app.akaread.data.download.DownloadManager
import app.akaread.data.preference.MARK_DUPLICATE_CHAPTER_READ_NEW
import app.akaread.data.preference.PreferencesHelper
import app.akaread.di.AppGraph
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.online.HttpSource
import app.akaread.util.chapter.ChapterFilter.Companion.filterChaptersByScanlators
import app.akaread.util.manga.FetchInterval
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.TreeSet

/**
 * Helper method for syncing the list of chapters from the source with the ones from the database.
 *
 * @param db the database.
 * @param rawSourceChapters a list of chapters from the source.
 * @param manga the manga of the chapters.
 * @param source the source of the chapters.
 * @return a pair of new insertions and deletions.
 */
@Suppress("DEPRECATION")
fun syncChaptersWithSource(
    db: DatabaseHelper,
    rawSourceChapters: List<SChapter>,
    manga: Manga,
    source: Source,
): Pair<List<Chapter>, List<Chapter>> {
    if (rawSourceChapters.isEmpty()) {
        throw Exception("No chapters found")
    }

    val downloadManager: DownloadManager = AppGraph.get().downloadManager
    val preferences: PreferencesHelper = AppGraph.get().preferencesHelper
    // Chapters from db.
    val dbChapters = db.getChapters(manga).executeAsBlocking()

    val markDuplicateAsRead =
        preferences.markDuplicateReadChapterAsRead().get().contains(MARK_DUPLICATE_CHAPTER_READ_NEW)
    val readChapterNumbers =
        dbChapters
            .asSequence()
            .filter { it.read && it.isRecognizedNumber }
            .map { it.chapter_number }
            .toSet()

    val explicitNonNumericNumbers = HashMap<String, String>()
    val sourceChapters =
        rawSourceChapters
            .distinctBy { it.url }
            .mapIndexed { i, sChapter ->
                Chapter.create().apply {
                    copyFrom(sChapter)
                    val explicitNumber = sChapter.number?.takeIf(String::isNotBlank)
                    if (explicitNumber != null && chapter_number < 0f) {
                        explicitNonNumericNumbers[url] = explicitNumber
                    }
                    name = with(ChapterSanitizer) { sChapter.name.sanitize(manga.title) }
                    manga_id = manga.id
                    source_order = i
                }
            }

    if (source is HttpSource) {
        sourceChapters.forEach { source.prepareNewChapter(it, manga) }
    }
    ChapterRecognition.parseChapterNumbers(manga, sourceChapters)
    if (explicitNonNumericNumbers.isNotEmpty()) {
        sourceChapters.forEach { chapter ->
            explicitNonNumericNumbers[chapter.url]?.let { explicitNumber ->
                chapter.number = explicitNumber
            }
        }
    }

    // Chapters from the source not in db.
    val toAdd = mutableListOf<Chapter>()

    // Chapters whose metadata have changed.
    val toChange = mutableListOf<Chapter>()

    val dbChaptersByUrl = HashMap<String, Chapter>(dbChapters.size)
    for (dbChapter in dbChapters) {
        dbChaptersByUrl.putIfAbsent(dbChapter.url, dbChapter)
    }
    val sourceChapterUrls = HashSet<String>(sourceChapters.size)

    for (sourceChapter in sourceChapters) {
        sourceChapterUrls.add(sourceChapter.url)
        val dbChapter = dbChaptersByUrl[sourceChapter.url]

        // Add the chapter if not in db already, or update if the metadata changed.
        if (dbChapter == null) {
            toAdd.add(sourceChapter)
        } else {
            if (shouldUpdateDbChapter(dbChapter, sourceChapter)) {
                if ((dbChapter.name != sourceChapter.name || dbChapter.scanlator != sourceChapter.scanlator) &&
                    downloadManager.isChapterDownloaded(dbChapter, manga)
                ) {
                    downloadManager.renameChapter(source, manga, dbChapter, sourceChapter)
                }
                applySourceChapterMetadata(dbChapter, sourceChapter)
                toChange.add(dbChapter)
            }
        }
    }

    val duplicateReadChapterUrls = mutableSetOf<String>()
    toAdd.forEach {
        if (markDuplicateAsRead && it.isRecognizedNumber && it.chapter_number in readChapterNumbers) {
            it.read = true
            duplicateReadChapterUrls.add(it.url)
        }
    }

    // Chapters from the db not in the source.
    val toDelete = dbChapters.filterNot { it.url in sourceChapterUrls }

    // Return if there's nothing to add, delete or change, avoid unnecessary db transactions.
    if (toAdd.isEmpty() && toDelete.isEmpty() && toChange.isEmpty()) {
        val newestDate = dbChapters.maxOfOrNull { it.date_upload } ?: 0L
        if (newestDate != 0L && newestDate != manga.last_update) {
            manga.last_update = newestDate
            db.updateLastUpdated(manga).executeAsBlocking()
        }
        updateMangaFetchInterval(db, manga, dbChapters, foundRelease = false)
        return Pair(emptyList(), emptyList())
    }

    val reAddedSet = HashSet<Chapter>()

    db.inTransaction {
        if (toDelete.isNotEmpty()) {
            db.deleteChapters(toDelete).executeAsBlocking()
        }

        if (toAdd.isNotEmpty()) {
            reAddedSet.addAll(reconcileReAddedChapters(toAdd, toDelete, Date().time))
            val chapters = db.insertChapters(toAdd).executeAsBlocking()
            toAdd.forEach { chapter ->
                chapter.id = chapters.results().getValue(chapter).insertedId()
            }
        }

        if (toChange.isNotEmpty()) {
            db.insertChapters(toChange).executeAsBlocking()
        }

        // Fix order in source.
        db.fixChaptersSourceOrder(sourceChapters).executeAsBlocking()

        // Set this manga as updated since chapters were changed
        val updatedChapters = db.getChapters(manga).executeAsBlocking()
        val newestChapterDate = updatedChapters.maxOfOrNull { it.date_upload } ?: 0L
        if (newestChapterDate == 0L) {
            if (toAdd.isNotEmpty()) {
                manga.last_update = Date().time
            }
        } else {
            manga.last_update = newestChapterDate
        }
        db.updateLastUpdated(manga).executeAsBlocking()
        val foundNewRelease =
            toAdd
                .asSequence()
                .filterNot { it in reAddedSet || it.url in duplicateReadChapterUrls }
                .toList()
                .filterChaptersByScanlators(manga)
                .isNotEmpty()
        updateMangaFetchInterval(db, manga, updatedChapters, foundRelease = foundNewRelease)
    }
    return Pair(
        toAdd
            .filterNot { it in reAddedSet || it.url in duplicateReadChapterUrls }
            .filterChaptersByScanlators(manga),
        filterDeletedNotReAdded(toDelete, reAddedSet),
    )
}

internal fun reconcileReAddedChapters(
    toAdd: List<Chapter>,
    toDelete: List<Chapter>,
    nowStart: Long,
): Set<Chapter> {
    val deletedChapterNumbers = TreeSet<Float>()
    val deletedReadChapterNumbers = TreeSet<Float>()
    val earliestDeletedFetchByNumber = HashMap<Float, Long>()
    for (c in toDelete) {
        if (c.read) {
            deletedReadChapterNumbers.add(c.chapter_number)
        }
        deletedChapterNumbers.add(c.chapter_number)
        val existing = earliestDeletedFetchByNumber[c.chapter_number]
        if (existing == null || c.date_fetch < existing) {
            earliestDeletedFetchByNumber[c.chapter_number] = c.date_fetch
        }
    }

    val reAddedSet = HashSet<Chapter>()
    var now = nowStart
    for (i in toAdd.indices.reversed()) {
        val chapter = toAdd[i]
        chapter.date_fetch = now++
        if (chapter.isRecognizedNumber && chapter.chapter_number in deletedChapterNumbers) {
            if (chapter.chapter_number in deletedReadChapterNumbers) {
                chapter.read = true
            }
            earliestDeletedFetchByNumber[chapter.chapter_number]?.let {
                chapter.date_fetch = it
            }
            reAddedSet.add(chapter)
        }
    }
    return reAddedSet
}

internal fun filterDeletedNotReAdded(
    toDelete: List<Chapter>,
    reAdded: Collection<Chapter>,
): List<Chapter> {
    if (toDelete.isEmpty() || reAdded.isEmpty()) return toDelete
    val reAddedNumbers =
        reAdded.mapNotNullTo(HashSet()) { chapter ->
            chapter.chapter_number.takeIf { chapter.isRecognizedNumber }
        }
    if (reAddedNumbers.isEmpty()) return toDelete
    return toDelete.filterNot { it.isRecognizedNumber && it.chapter_number in reAddedNumbers }
}

private fun updateMangaFetchInterval(
    db: DatabaseHelper,
    manga: Manga,
    chapters: List<Chapter>,
    foundRelease: Boolean,
) {
    if (manga.id == null) return
    val result =
        FetchInterval.calculate(
            manga = manga,
            chapters = chapters,
            today = LocalDate.now(),
            zone = ZoneId.systemDefault(),
            foundRelease = foundRelease,
        )
    if (result.fetchInterval != manga.fetch_interval || result.nextUpdate != manga.next_update) {
        manga.fetch_interval = result.fetchInterval
        manga.next_update = result.nextUpdate
        db.updateMangaFetchInterval(manga).executeAsBlocking()
    }
}

internal fun applySourceChapterMetadata(
    dbChapter: Chapter,
    sourceChapter: Chapter,
) {
    if (sourceChapter.scanlators.isNotEmpty()) {
        dbChapter.scanlators = sourceChapter.scanlators
    } else {
        dbChapter.scanlator = sourceChapter.scanlator
    }
    dbChapter.name = sourceChapter.name
    dbChapter.date_upload = sourceChapter.date_upload
    dbChapter.chapter_number = sourceChapter.chapter_number
    if (sourceChapter.number != null) {
        dbChapter.number = sourceChapter.number
    }
    dbChapter.source_order = sourceChapter.source_order
    dbChapter.thumbnail = sourceChapter.thumbnail
    dbChapter.volume = sourceChapter.volume
    dbChapter.language = sourceChapter.language
    dbChapter.note = sourceChapter.note
    dbChapter.stats = sourceChapter.stats
    dbChapter.memo = sourceChapter.memo
    dbChapter.hasMusic = sourceChapter.hasMusic
    dbChapter.contentAccess = sourceChapter.contentAccess
}

internal fun shouldUpdateDbChapter(
    dbChapter: Chapter,
    sourceChapter: Chapter,
): Boolean =
    dbChapter.scanlator != sourceChapter.scanlator ||
        dbChapter.name != sourceChapter.name ||
        dbChapter.date_upload != sourceChapter.date_upload ||
        dbChapter.chapter_number != sourceChapter.chapter_number ||
        dbChapter.number != sourceChapter.number ||
        dbChapter.source_order != sourceChapter.source_order ||
        dbChapter.thumbnail != sourceChapter.thumbnail ||
        dbChapter.volume != sourceChapter.volume ||
        dbChapter.language != sourceChapter.language ||
        dbChapter.note != sourceChapter.note ||
        dbChapter.stats != sourceChapter.stats ||
        dbChapter.memo != sourceChapter.memo ||
        dbChapter.hasMusic != sourceChapter.hasMusic ||
        dbChapter.contentAccess != sourceChapter.contentAccess
