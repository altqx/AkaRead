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

internal fun <T> AkaReadDatabase.queryRaw(
    sql: String,
    args: Array<out Any?> = emptyArray(),
    mapper: (Cursor) -> T,
): List<T> {
    val query = SimpleSQLiteQuery(sql, args)
    return openHelper.readableDatabase.query(query).use { cursor ->
        val items = ArrayList<T>(cursor.count.coerceAtLeast(0))
        while (cursor.moveToNext()) {
            items.add(mapper(cursor))
        }
        items
    }
}

internal fun Cursor.toLibraryManga(): LibraryManga {
    val manga = LibraryManga()
    mapBaseMangaFromCursor(manga, this)
    manga.unread = resolveChapterCount(manga, MangaTable.COL_UNREAD_COUNT, MangaTable.COL_UNREAD)
    manga.category = getInt(getColumnIndex(MangaTable.COL_CATEGORY))
    manga.read = resolveChapterCount(manga, MangaTable.COL_READ_COUNT, MangaTable.COL_HAS_READ)
    manga.bookmarkCount = getInt(getColumnIndex(MangaTable.COL_BOOKMARK_COUNT))
    manga.score = getFloat(getColumnIndex(MangaTable.COL_SCORE))
    manga.latestUpload = getLong(getColumnIndex(MangaTable.COL_LATEST_UPLOAD))
    return manga
}

internal fun Cursor.toMangaChapter(): MangaChapter {
    val manga = mapBaseMangaFromCursor(MangaImpl(), this)
    val chapter = mapChapterFromCursor(this)
    manga.id = chapter.manga_id
    manga.url = getString(getColumnIndex("mangaUrl"))
    return MangaChapter(manga, chapter)
}

internal fun Cursor.toMangaChapterHistory(): MangaChapterHistory {
    val manga = mapBaseMangaFromCursor(MangaImpl(), this)
    val chapter =
        if (!isNull(getColumnIndex(ChapterTable.COL_MANGA_ID))) {
            mapChapterFromCursor(this)
        } else {
            ChapterImpl()
        }
    val history =
        if (!isNull(getColumnIndex(HistoryTable.COL_ID))) {
            mapHistoryFromCursor(this)
        } else {
            HistoryImpl().apply {
                val lastReadIndex = getColumnIndex(HistoryTable.COL_LAST_READ)
                last_read = if (lastReadIndex >= 0) getLong(lastReadIndex) else 0L
            }
        }
    if (chapter.id != null) {
        manga.id = chapter.manga_id
        manga.url = getString(getColumnIndex("mangaUrl"))
        val chapterUrlIndex = getColumnIndex("chapterUrl")
        if (chapterUrlIndex >= 0) {
            chapter.url = getString(chapterUrlIndex)
        }
    }
    if (history.id != null) {
        chapter.id = history.chapter_id
    }
    return MangaChapterHistory(manga, chapter, history)
}

private fun mapBaseMangaFromCursor(
    manga: Manga,
    cursor: Cursor,
): Manga =
    manga.apply {
        id = cursor.getLong(cursor.getColumnIndex(MangaTable.COL_ID))
        source = cursor.getLong(cursor.getColumnIndex(MangaTable.COL_SOURCE))
        url = cursor.getString(cursor.getColumnIndex(MangaTable.COL_URL))
        artist = cursor.getString(cursor.getColumnIndex(MangaTable.COL_ARTIST))
        author = cursor.getString(cursor.getColumnIndex(MangaTable.COL_AUTHOR))
        description = cursor.getString(cursor.getColumnIndex(MangaTable.COL_DESCRIPTION))
        genre = cursor.getString(cursor.getColumnIndex(MangaTable.COL_GENRE))
        title = cursor.getString(cursor.getColumnIndex(MangaTable.COL_TITLE))
        status = cursor.getInt(cursor.getColumnIndex(MangaTable.COL_STATUS))
        thumbnail_url = cursor.getString(cursor.getColumnIndex(MangaTable.COL_THUMBNAIL_URL))
        favorite = cursor.getInt(cursor.getColumnIndex(MangaTable.COL_FAVORITE)) == 1
        last_update = cursor.getLong(cursor.getColumnIndex(MangaTable.COL_LAST_UPDATE))
        initialized = cursor.getInt(cursor.getColumnIndex(MangaTable.COL_INITIALIZED)) == 1
        viewer_flags = cursor.getInt(cursor.getColumnIndex(MangaTable.COL_VIEWER))
        chapter_flags = cursor.getInt(cursor.getColumnIndex(MangaTable.COL_CHAPTER_FLAGS))
        hide_title = cursor.getInt(cursor.getColumnIndex(MangaTable.COL_HIDE_TITLE)) == 1
        date_added = cursor.getLong(cursor.getColumnIndex(MangaTable.COL_DATE_ADDED))
        filtered_scanlators = cursor.getString(cursor.getColumnIndex(MangaTable.COL_FILTERED_SCANLATORS))
        update_strategy = updateStrategyAdapter.decode(cursor.getInt(cursor.getColumnIndex(MangaTable.COL_UPDATE_STRATEGY)))
        memo = memoAdapter.decode(cursor.getString(cursor.getColumnIndex(MangaTable.COL_MEMO)).orEmpty())
        notes = cursor.getString(cursor.getColumnIndex(MangaTable.COL_NOTES)).orEmpty()
        fetch_interval = cursor.getInt(cursor.getColumnIndex(MangaTable.COL_FETCH_INTERVAL))
        next_update = cursor.getLong(cursor.getColumnIndex(MangaTable.COL_NEXT_UPDATE))
    }

private fun mapChapterFromCursor(cursor: Cursor): Chapter =
    ChapterImpl().apply {
        id = cursor.getLong(cursor.getColumnIndex(ChapterTable.COL_ID))
        manga_id = cursor.getLong(cursor.getColumnIndex(ChapterTable.COL_MANGA_ID))
        url = cursor.getString(cursor.getColumnIndex(ChapterTable.COL_URL))
        name = cursor.getString(cursor.getColumnIndex(ChapterTable.COL_NAME))
        scanlator = cursor.getString(cursor.getColumnIndex(ChapterTable.COL_SCANLATOR))
        read = cursor.getInt(cursor.getColumnIndex(ChapterTable.COL_READ)) == 1
        bookmark = cursor.getInt(cursor.getColumnIndex(ChapterTable.COL_BOOKMARK)) == 1
        date_fetch = cursor.getLong(cursor.getColumnIndex(ChapterTable.COL_DATE_FETCH))
        date_upload = cursor.getLong(cursor.getColumnIndex(ChapterTable.COL_DATE_UPLOAD))
        last_page_read = cursor.getInt(cursor.getColumnIndex(ChapterTable.COL_LAST_PAGE_READ))
        pages_left = cursor.getInt(cursor.getColumnIndex(ChapterTable.COL_PAGES_LEFT))
        chapter_number = cursor.getFloat(cursor.getColumnIndex(ChapterTable.COL_CHAPTER_NUMBER))
        source_order = cursor.getInt(cursor.getColumnIndex(ChapterTable.COL_SOURCE_ORDER))
        val thumbnailUrlIndex = cursor.getColumnIndex(ChapterTable.COL_THUMBNAIL_URL)
        thumbnail_url = if (thumbnailUrlIndex >= 0) cursor.getString(thumbnailUrlIndex) else null
        memo = memoAdapter.decode(cursor.getString(cursor.getColumnIndex(ChapterTable.COL_MEMO)).orEmpty())
    }

private fun mapHistoryFromCursor(cursor: Cursor): History =
    HistoryImpl().apply {
        id = cursor.getLong(cursor.getColumnIndex(HistoryTable.COL_ID))
        chapter_id = cursor.getLong(cursor.getColumnIndex(HistoryTable.COL_CHAPTER_ID))
        last_read = cursor.getLong(cursor.getColumnIndex(HistoryTable.COL_LAST_READ))
        time_read = cursor.getLong(cursor.getColumnIndex(HistoryTable.COL_TIME_READ))
    }

private fun Cursor.resolveChapterCount(
    manga: LibraryManga,
    countColumn: String,
    scanlatorListColumn: String,
): Int {
    val excludedScanlators = ChapterUtil.getExcludedScanlators(manga.filtered_scanlators)
    if (excludedScanlators.isEmpty()) {
        return getInt(getColumnIndex(countColumn))
    }
    val columnIndex = getColumnIndex(scanlatorListColumn)
    if (isNull(columnIndex)) return 0
    return getString(columnIndex).split(" [.] ").count { !ChapterUtil.isChapterExcluded(it, excludedScanlators) }
}
