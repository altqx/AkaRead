package app.akaread.data.database

import android.database.Cursor
import androidx.sqlite.db.SimpleSQLiteQuery
import app.akaread.core.database.AkaReadDatabase
import app.akaread.core.database.entity.CategoryEntity
import app.akaread.core.database.entity.ChapterEntity
import app.akaread.core.database.entity.HistoryEntity
import app.akaread.core.database.entity.MangaCategoryEntity
import app.akaread.core.database.entity.MangaEntity
import app.akaread.core.database.entity.StubSourceEntity
import app.akaread.core.database.entity.TrackEntity
import app.akaread.data.database.models.Category
import app.akaread.data.database.models.CategoryImpl
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.ChapterImpl
import app.akaread.data.database.models.History
import app.akaread.data.database.models.HistoryImpl
import app.akaread.data.database.models.LibraryManga
import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.MangaCategory
import app.akaread.data.database.models.MangaChapter
import app.akaread.data.database.models.MangaChapterHistory
import app.akaread.data.database.models.MangaImpl
import app.akaread.data.database.models.StubSource
import app.akaread.data.database.models.Track
import app.akaread.data.database.models.TrackImpl
import app.akaread.data.database.tables.ChapterTable
import app.akaread.data.database.tables.HistoryTable
import app.akaread.data.database.tables.MangaTable
import app.akaread.util.chapter.ChapterUtil
import eu.kanade.tachiyomi.source.model.SChapter

internal const val SQLITE_BATCH_SIZE = 500
internal const val COL_MANGA_COUNT = "manga_count"

internal fun MangaEntity.toAppModel(): Manga =
    MangaImpl().apply {
        id = this@toAppModel.id
        source = this@toAppModel.source
        url = this@toAppModel.url
        artist = this@toAppModel.artist
        author = this@toAppModel.author
        description = this@toAppModel.description
        genre = this@toAppModel.genre
        title = this@toAppModel.title
        status = this@toAppModel.status
        thumbnail_url = this@toAppModel.thumbnailUrl
        favorite = this@toAppModel.favorite
        last_update = this@toAppModel.lastUpdate
        initialized = this@toAppModel.initialized
        viewer_flags = this@toAppModel.viewer
        hide_title = this@toAppModel.hideTitle
        chapter_flags = this@toAppModel.chapterFlags
        date_added = this@toAppModel.dateAdded
        filtered_scanlators = this@toAppModel.filteredScanlators
        update_strategy = updateStrategyAdapter.decode(this@toAppModel.updateStrategy)
        memo = this@toAppModel.memo
        notes = this@toAppModel.notes
        fetch_interval = this@toAppModel.fetchInterval
        next_update = this@toAppModel.nextUpdate
        decodeMangaRichMetadata(this@toAppModel.richMetadata, this)
        source_migrator_version = this@toAppModel.sourceMigratorVersion
    }

internal fun Manga.toRoomEntity(): MangaEntity =
    MangaEntity(
        id = id ?: 0L,
        source = source,
        url = url,
        artist = originalArtist,
        author = originalAuthor,
        description = originalDescription,
        genre = originalGenre,
        title = originalTitle,
        status = originalStatus,
        thumbnailUrl = thumbnail_url,
        favorite = favorite,
        lastUpdate = last_update,
        initialized = initialized,
        viewer = viewer_flags,
        hideTitle = hide_title,
        chapterFlags = chapter_flags,
        dateAdded = date_added,
        filteredScanlators = filtered_scanlators,
        updateStrategy = updateStrategyAdapter.encode(update_strategy),
        memo = memo,
        notes = notes,
        fetchInterval = fetch_interval,
        nextUpdate = next_update,
        richMetadata = encodeMangaRichMetadata(this),
        sourceMigratorVersion = source_migrator_version,
    )

internal fun ChapterEntity.toAppModel(): Chapter =
    ChapterImpl().apply {
        id = this@toAppModel.id
        manga_id = this@toAppModel.mangaId
        url = this@toAppModel.url
        name = this@toAppModel.name
        scanlator = this@toAppModel.scanlator
        read = this@toAppModel.read
        bookmark = this@toAppModel.bookmark
        last_page_read = this@toAppModel.lastPageRead
        pages_left = this@toAppModel.pagesLeft
        chapter_number = this@toAppModel.chapterNumber
        source_order = this@toAppModel.sourceOrder
        date_fetch = this@toAppModel.dateFetch
        date_upload = this@toAppModel.dateUpload
        memo = this@toAppModel.memo
        thumbnail_url = this@toAppModel.thumbnailUrl
        hasMusic = this@toAppModel.hasMusic
        contentAccess = decodeContentAccess(this@toAppModel.contentAccess)
        decodeChapterRichMetadata(this@toAppModel.richMetadata, this)
    }

internal fun Chapter.toRoomEntity(): ChapterEntity =
    ChapterEntity(
        id = id ?: 0L,
        mangaId = manga_id ?: 0L,
        url = url,
        name = name,
        scanlator = scanlator,
        read = read,
        bookmark = bookmark,
        lastPageRead = last_page_read,
        pagesLeft = pages_left,
        chapterNumber = chapter_number,
        sourceOrder = source_order,
        dateFetch = date_fetch,
        dateUpload = date_upload,
        memo = memo,
        thumbnailUrl = thumbnail_url,
        hasMusic = hasMusic,
        contentAccess = encodeContentAccess(contentAccess),
        richMetadata = encodeChapterRichMetadata(this),
    )

internal fun CategoryEntity.toAppModel(): Category =
    CategoryImpl().apply {
        id = this@toAppModel.id
        name = this@toAppModel.name
        order = this@toAppModel.sort
        flags = this@toAppModel.flags
        val orderString = this@toAppModel.mangaOrder
        when {
            orderString.isBlank() -> {
                mangaSort = 'a'
                mangaOrder = emptyList()
            }
            orderString.firstOrNull()?.isLetter() == true -> {
                mangaSort = orderString.first()
                mangaOrder = emptyList()
            }
            else -> mangaOrder = orderString.split("/").mapNotNull { it.toLongOrNull() }
        }
    }

internal fun Category.toRoomEntity(): CategoryEntity =
    CategoryEntity(
        id = id ?: 0,
        name = name,
        sort = order,
        flags = flags,
        mangaOrder = mangaSort?.toString() ?: mangaOrder.joinToString("/"),
    )

internal fun MangaCategoryEntity.toAppModel(): MangaCategory =
    MangaCategory().apply {
        id = this@toAppModel.id
        manga_id = this@toAppModel.mangaId
        category_id = this@toAppModel.categoryId
    }

internal fun MangaCategory.toRoomEntity(): MangaCategoryEntity =
    MangaCategoryEntity(
        id = id ?: 0L,
        mangaId = manga_id ?: 0L,
        categoryId = category_id ?: 0,
    )

internal fun TrackEntity.toAppModel(): Track =
    TrackImpl().apply {
        id = this@toAppModel.id
        manga_id = this@toAppModel.mangaId
        sync_id = this@toAppModel.syncId
        media_id = this@toAppModel.remoteId
        library_id = this@toAppModel.libraryId
        title = this@toAppModel.title
        last_chapter_read = this@toAppModel.lastChapterRead
        total_chapters = this@toAppModel.totalChapters
        status = this@toAppModel.status
        score = this@toAppModel.score
        tracking_url = this@toAppModel.remoteUrl
        started_reading_date = this@toAppModel.startDate
        finished_reading_date = this@toAppModel.finishDate
        private = this@toAppModel.private
    }

internal fun Track.toRoomEntity(): TrackEntity =
    TrackEntity(
        id = id ?: 0L,
        mangaId = manga_id,
        syncId = sync_id,
        remoteId = media_id,
        libraryId = library_id,
        title = title,
        lastChapterRead = last_chapter_read,
        totalChapters = total_chapters,
        status = status,
        score = score,
        remoteUrl = tracking_url,
        startDate = started_reading_date,
        finishDate = finished_reading_date,
        private = private,
    )

internal fun HistoryEntity.toAppModel(): History =
    HistoryImpl().apply {
        id = this@toAppModel.id
        chapter_id = this@toAppModel.chapterId
        last_read = this@toAppModel.lastRead
        time_read = this@toAppModel.timeRead
    }

internal fun StubSourceEntity.toAppModel(): StubSource =
    StubSource(
        id = id,
        lang = lang,
        name = name,
    )

internal fun StubSource.toRoomEntity(): StubSourceEntity =
    StubSourceEntity(
        id = id,
        lang = lang,
        name = name,
    )

internal fun Long.toDbPutResult(): DbPutResult =
    if (this != -1L) {
        DbPutResult(insertedId = this)
    } else {
        DbPutResult(numberOfRowsUpdated = 1)
    }

private class CursorIndexCache(
    val cursor: Cursor,
) {
    var libraryManga: LibraryMangaColumns? = null
    var mangaChapter: MangaChapterColumns? = null
    var mangaChapterHistory: MangaChapterHistoryColumns? = null
}

private val activeCursorCache = ThreadLocal<CursorIndexCache?>()

private fun Cursor.columnIndexOrFallback(
    preferred: String,
    fallback: String,
): Int {
    val index = getColumnIndex(preferred)
    return if (index >= 0) index else getColumnIndex(fallback)
}

private class BaseMangaColumns(
    cursor: Cursor,
) {
    val id = cursor.columnIndexOrFallback("mangaId", MangaTable.COL_ID)
    val source = cursor.getColumnIndex(MangaTable.COL_SOURCE)
    val url = cursor.columnIndexOrFallback("mangaUrl", MangaTable.COL_URL)
    val artist = cursor.getColumnIndex(MangaTable.COL_ARTIST)
    val author = cursor.getColumnIndex(MangaTable.COL_AUTHOR)
    val description = cursor.getColumnIndex(MangaTable.COL_DESCRIPTION)
    val genre = cursor.getColumnIndex(MangaTable.COL_GENRE)
    val title = cursor.getColumnIndex(MangaTable.COL_TITLE)
    val status = cursor.getColumnIndex(MangaTable.COL_STATUS)
    val thumbnailUrl = cursor.getColumnIndex(MangaTable.COL_THUMBNAIL_URL)
    val favorite = cursor.getColumnIndex(MangaTable.COL_FAVORITE)
    val lastUpdate = cursor.getColumnIndex(MangaTable.COL_LAST_UPDATE)
    val initialized = cursor.getColumnIndex(MangaTable.COL_INITIALIZED)
    val viewer = cursor.getColumnIndex(MangaTable.COL_VIEWER)
    val chapterFlags = cursor.getColumnIndex(MangaTable.COL_CHAPTER_FLAGS)
    val hideTitle = cursor.getColumnIndex(MangaTable.COL_HIDE_TITLE)
    val dateAdded = cursor.getColumnIndex(MangaTable.COL_DATE_ADDED)
    val filteredScanlators = cursor.getColumnIndex(MangaTable.COL_FILTERED_SCANLATORS)
    val updateStrategy = cursor.getColumnIndex(MangaTable.COL_UPDATE_STRATEGY)
    val memo = cursor.columnIndexOrFallback("mangaMemo", MangaTable.COL_MEMO)
    val notes = cursor.getColumnIndex(MangaTable.COL_NOTES)
    val fetchInterval = cursor.getColumnIndex(MangaTable.COL_FETCH_INTERVAL)
    val nextUpdate = cursor.getColumnIndex(MangaTable.COL_NEXT_UPDATE)
    val richMetadata = cursor.columnIndexOrFallback("mangaRichMetadata", MangaTable.COL_RICH_METADATA)
    val sourceMigratorVersion = cursor.getColumnIndex(MangaTable.COL_SOURCE_MIGRATOR_VERSION)
}

private class ChapterColumns(
    cursor: Cursor,
) {
    val id = cursor.columnIndexOrFallback("chapterId", ChapterTable.COL_ID)
    val mangaId = cursor.getColumnIndex(ChapterTable.COL_MANGA_ID)
    val url = cursor.columnIndexOrFallback("chapterUrl", ChapterTable.COL_URL)
    val name = cursor.getColumnIndex(ChapterTable.COL_NAME)
    val scanlator = cursor.getColumnIndex(ChapterTable.COL_SCANLATOR)
    val read = cursor.getColumnIndex(ChapterTable.COL_READ)
    val bookmark = cursor.getColumnIndex(ChapterTable.COL_BOOKMARK)
    val dateFetch = cursor.getColumnIndex(ChapterTable.COL_DATE_FETCH)
    val dateUpload = cursor.getColumnIndex(ChapterTable.COL_DATE_UPLOAD)
    val lastPageRead = cursor.getColumnIndex(ChapterTable.COL_LAST_PAGE_READ)
    val pagesLeft = cursor.getColumnIndex(ChapterTable.COL_PAGES_LEFT)
    val chapterNumber = cursor.getColumnIndex(ChapterTable.COL_CHAPTER_NUMBER)
    val sourceOrder = cursor.getColumnIndex(ChapterTable.COL_SOURCE_ORDER)
    val thumbnailUrl = cursor.getColumnIndex(ChapterTable.COL_THUMBNAIL_URL)
    val memo = cursor.columnIndexOrFallback("chapterMemo", ChapterTable.COL_MEMO)
    val hasMusic = cursor.getColumnIndex(ChapterTable.COL_HAS_MUSIC)
    val contentAccess = cursor.getColumnIndex(ChapterTable.COL_CONTENT_ACCESS)
    val richMetadata = cursor.columnIndexOrFallback("chapterRichMetadata", ChapterTable.COL_RICH_METADATA)
}

private class HistoryColumns(
    cursor: Cursor,
) {
    val id = cursor.getColumnIndex(HistoryTable.COL_ID)
    val chapterId = cursor.getColumnIndex(HistoryTable.COL_CHAPTER_ID)
    val lastRead = cursor.getColumnIndex(HistoryTable.COL_LAST_READ)
    val timeRead = cursor.getColumnIndex(HistoryTable.COL_TIME_READ)
}

private class LibraryMangaColumns(
    cursor: Cursor,
) {
    val manga = BaseMangaColumns(cursor)
    val unreadCount = cursor.getColumnIndex(MangaTable.COL_UNREAD_COUNT)
    val unread = cursor.getColumnIndex(MangaTable.COL_UNREAD)
    val category = cursor.getColumnIndex(MangaTable.COL_CATEGORY)
    val readCount = cursor.getColumnIndex(MangaTable.COL_READ_COUNT)
    val hasRead = cursor.getColumnIndex(MangaTable.COL_HAS_READ)
    val bookmarkCount = cursor.getColumnIndex(MangaTable.COL_BOOKMARK_COUNT)
    val score = cursor.getColumnIndex(MangaTable.COL_SCORE)
    val latestUpload = cursor.getColumnIndex(MangaTable.COL_LATEST_UPLOAD)
}

private class MangaChapterColumns(
    cursor: Cursor,
) {
    val manga = BaseMangaColumns(cursor)
    val chapter = ChapterColumns(cursor)
}

private class MangaChapterHistoryColumns(
    cursor: Cursor,
) {
    val manga = BaseMangaColumns(cursor)
    val chapter = ChapterColumns(cursor)
    val history = HistoryColumns(cursor)
}

internal fun <T> AkaReadDatabase.queryRaw(
    sql: String,
    args: Array<out Any?> = emptyArray(),
    mapper: (Cursor) -> T,
): List<T> {
    val query = SimpleSQLiteQuery(sql, args)
    return openHelper.readableDatabase.query(query).use { cursor ->
        val previous = activeCursorCache.get()
        activeCursorCache.set(CursorIndexCache(cursor))
        try {
            val items = ArrayList<T>()
            while (cursor.moveToNext()) {
                items.add(mapper(cursor))
            }
            items
        } finally {
            activeCursorCache.set(previous)
        }
    }
}

private fun Cursor.libraryMangaColumns(): LibraryMangaColumns {
    val cache = activeCursorCache.get()?.takeIf { it.cursor === this } ?: return LibraryMangaColumns(this)
    return cache.libraryManga ?: LibraryMangaColumns(this).also { cache.libraryManga = it }
}

private fun Cursor.mangaChapterColumns(): MangaChapterColumns {
    val cache = activeCursorCache.get()?.takeIf { it.cursor === this } ?: return MangaChapterColumns(this)
    return cache.mangaChapter ?: MangaChapterColumns(this).also { cache.mangaChapter = it }
}

private fun Cursor.mangaChapterHistoryColumns(): MangaChapterHistoryColumns {
    val cache = activeCursorCache.get()?.takeIf { it.cursor === this } ?: return MangaChapterHistoryColumns(this)
    return cache.mangaChapterHistory ?: MangaChapterHistoryColumns(this).also { cache.mangaChapterHistory = it }
}

internal fun Cursor.toLibraryManga(): LibraryManga {
    val cols = libraryMangaColumns()
    val manga = LibraryManga()
    mapBaseMangaFromCursor(manga, this, cols.manga)
    manga.unread = resolveChapterCount(manga, cols.unreadCount, cols.unread)
    manga.category = getInt(cols.category)
    manga.read = resolveChapterCount(manga, cols.readCount, cols.hasRead)
    manga.bookmarkCount = getInt(cols.bookmarkCount)
    manga.score = getFloat(cols.score)
    manga.latestUpload = getLong(cols.latestUpload)
    return manga
}

internal fun Cursor.toMangaChapter(): MangaChapter {
    val cols = mangaChapterColumns()
    val manga = mapBaseMangaFromCursor(MangaImpl(), this, cols.manga)
    val chapter = mapChapterFromCursor(this, cols.chapter)
    if (cols.manga.id == cols.chapter.id) {
        manga.id = chapter.manga_id
    }
    return MangaChapter(manga, chapter)
}

internal fun Cursor.toMangaChapterHistory(): MangaChapterHistory {
    val cols = mangaChapterHistoryColumns()
    val manga = mapBaseMangaFromCursor(MangaImpl(), this, cols.manga)
    val chapter =
        if (!isNull(cols.chapter.mangaId)) {
            mapChapterFromCursor(this, cols.chapter)
        } else {
            ChapterImpl()
        }
    val history =
        if (!isNull(cols.history.id)) {
            mapHistoryFromCursor(this, cols.history)
        } else {
            HistoryImpl().apply {
                last_read = if (cols.history.lastRead >= 0) getLong(cols.history.lastRead) else 0L
            }
        }
    if (chapter.id != null && cols.manga.id == cols.chapter.id) {
        manga.id = chapter.manga_id
    }
    if (history.id != null) {
        chapter.id = history.chapter_id
    }
    return MangaChapterHistory(manga, chapter, history)
}

private fun mapBaseMangaFromCursor(
    manga: Manga,
    cursor: Cursor,
    cols: BaseMangaColumns,
): Manga =
    manga.apply {
        id = cursor.getLong(cols.id)
        source = cursor.getLong(cols.source)
        url = cursor.getString(cols.url)
        artist = cursor.getString(cols.artist)
        author = cursor.getString(cols.author)
        description = cursor.getString(cols.description)
        genre = cursor.getString(cols.genre)
        title = cursor.getString(cols.title)
        status = cursor.getInt(cols.status)
        thumbnail_url = cursor.getString(cols.thumbnailUrl)
        favorite = cursor.getInt(cols.favorite) == 1
        last_update = cursor.getLong(cols.lastUpdate)
        initialized = cursor.getInt(cols.initialized) == 1
        viewer_flags = cursor.getInt(cols.viewer)
        chapter_flags = cursor.getInt(cols.chapterFlags)
        hide_title = cursor.getInt(cols.hideTitle) == 1
        date_added = cursor.getLong(cols.dateAdded)
        filtered_scanlators = cursor.getString(cols.filteredScanlators)
        update_strategy = updateStrategyAdapter.decode(cursor.getInt(cols.updateStrategy))
        memo = memoAdapter.decode(cursor.getString(cols.memo).orEmpty())
        notes = cursor.getString(cols.notes).orEmpty()
        fetch_interval = cursor.getInt(cols.fetchInterval)
        next_update = cursor.getLong(cols.nextUpdate)
        if (cols.richMetadata >= 0) {
            decodeMangaRichMetadata(cursor.getString(cols.richMetadata), this)
        }
        source_migrator_version = if (cols.sourceMigratorVersion >= 0) cursor.getInt(cols.sourceMigratorVersion) else 0
    }

private fun mapChapterFromCursor(
    cursor: Cursor,
    cols: ChapterColumns,
): Chapter =
    ChapterImpl().apply {
        id = cursor.getLong(cols.id)
        manga_id = cursor.getLong(cols.mangaId)
        url = cursor.getString(cols.url)
        name = cursor.getString(cols.name)
        scanlator = cursor.getString(cols.scanlator)
        read = cursor.getInt(cols.read) == 1
        bookmark = cursor.getInt(cols.bookmark) == 1
        date_fetch = cursor.getLong(cols.dateFetch)
        date_upload = cursor.getLong(cols.dateUpload)
        last_page_read = cursor.getInt(cols.lastPageRead)
        pages_left = cursor.getInt(cols.pagesLeft)
        chapter_number = cursor.getFloat(cols.chapterNumber)
        source_order = cursor.getInt(cols.sourceOrder)
        thumbnail_url = if (cols.thumbnailUrl >= 0) cursor.getString(cols.thumbnailUrl) else null
        memo = memoAdapter.decode(cursor.getString(cols.memo).orEmpty())
        hasMusic = cols.hasMusic >= 0 && cursor.getInt(cols.hasMusic) == 1
        contentAccess =
            if (cols.contentAccess >= 0) {
                decodeContentAccess(cursor.getString(cols.contentAccess))
            } else {
                SChapter.ContentAccess.Open
            }
        if (cols.richMetadata >= 0) {
            decodeChapterRichMetadata(cursor.getString(cols.richMetadata), this)
        }
    }

private fun mapHistoryFromCursor(
    cursor: Cursor,
    cols: HistoryColumns,
): History =
    HistoryImpl().apply {
        id = cursor.getLong(cols.id)
        chapter_id = cursor.getLong(cols.chapterId)
        last_read = cursor.getLong(cols.lastRead)
        time_read = cursor.getLong(cols.timeRead)
    }

private fun Cursor.resolveChapterCount(
    manga: LibraryManga,
    countIndex: Int,
    scanlatorListIndex: Int,
): Int {
    val totalCount = getInt(countIndex)
    if (totalCount == 0) return 0
    val excludedScanlators = ChapterUtil.getExcludedScanlators(manga.filtered_scanlators)
    if (excludedScanlators.isEmpty()) {
        return totalCount
    }
    if (isNull(scanlatorListIndex)) return 0
    return getString(scanlatorListIndex).split(" [.] ").count { !ChapterUtil.isChapterExcluded(it, excludedScanlators) }
}
