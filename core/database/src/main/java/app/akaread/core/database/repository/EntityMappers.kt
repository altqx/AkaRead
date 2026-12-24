package app.akaread.core.database.repository

import app.akaread.core.database.entity.CategoryEntity
import app.akaread.core.database.entity.ChapterEntity
import app.akaread.core.database.entity.HistoryEntity
import app.akaread.core.database.entity.MangaEntity
import app.akaread.core.database.entity.PageBookmarkEntity
import app.akaread.core.database.entity.ReadingSessionEntity
import app.akaread.core.database.entity.StubSourceEntity
import app.akaread.core.database.entity.TrackEntity
import app.akaread.core.model.Category
import app.akaread.core.model.Chapter
import app.akaread.core.model.History
import app.akaread.core.model.PageBookmark
import app.akaread.core.model.ReadingSession
import app.akaread.core.model.Series
import app.akaread.core.model.StubSource
import app.akaread.core.model.Track

internal const val SQLITE_BATCH_SIZE = 500

private const val GENRE_SEPARATOR = ", "
private const val SCANLATOR_SEPARATOR = " & "
private const val CATEGORY_ORDER_SEPARATOR = "/"

internal fun MangaEntity.toDomain(): Series =
    Series(
        id = id,
        sourceId = source,
        url = url,
        title = title,
        artist = artist,
        author = author,
        description = description,
        genres = parseGenres(genre),
        status = status,
        thumbnailUrl = thumbnailUrl,
        favorite = favorite,
        lastUpdate = lastUpdate,
        initialized = initialized,
        viewerFlags = viewer,
        hideTitle = hideTitle,
        chapterFlags = chapterFlags,
        dateAdded = dateAdded,
        filteredScanlators = parseScanlators(filteredScanlators),
        updateStrategy = updateStrategy,
        memo = memo,
        notes = notes,
        fetchInterval = fetchInterval,
        nextUpdate = nextUpdate,
        richMetadata = richMetadata,
        sourceMigratorVersion = sourceMigratorVersion,
    )

internal fun Series.toEntity(): MangaEntity =
    MangaEntity(
        id = id,
        source = sourceId,
        url = url,
        artist = artist,
        author = author,
        description = description,
        genre = genres.takeIf { it.isNotEmpty() }?.joinToString(GENRE_SEPARATOR),
        title = title,
        status = status,
        thumbnailUrl = thumbnailUrl,
        favorite = favorite,
        lastUpdate = lastUpdate,
        initialized = initialized,
        viewer = viewerFlags,
        hideTitle = hideTitle,
        chapterFlags = chapterFlags,
        dateAdded = dateAdded,
        filteredScanlators = filteredScanlators.takeIf { it.isNotEmpty() }?.joinToString(SCANLATOR_SEPARATOR),
        updateStrategy = updateStrategy,
        memo = memo,
        notes = notes,
        fetchInterval = fetchInterval,
        nextUpdate = nextUpdate,
        richMetadata = richMetadata,
        sourceMigratorVersion = sourceMigratorVersion,
    )

internal fun ChapterEntity.toDomain(): Chapter =
    Chapter(
        id = id,
        seriesId = mangaId,
        url = url,
        name = name,
        scanlator = scanlator,
        read = read,
        bookmark = bookmark,
        lastPageRead = lastPageRead,
        pagesLeft = pagesLeft,
        chapterNumber = chapterNumber,
        sourceOrder = sourceOrder,
        dateFetch = dateFetch,
        dateUpload = dateUpload,
        memo = memo,
        thumbnailUrl = thumbnailUrl,
        hasMusic = hasMusic,
        contentAccess = contentAccess,
        richMetadata = richMetadata,
    )

internal fun Chapter.toEntity(): ChapterEntity =
    ChapterEntity(
        id = id,
        mangaId = seriesId,
        url = url,
        name = name,
        scanlator = scanlator,
        read = read,
        bookmark = bookmark,
        lastPageRead = lastPageRead,
        pagesLeft = pagesLeft,
        chapterNumber = chapterNumber,
        sourceOrder = sourceOrder,
        dateFetch = dateFetch,
        dateUpload = dateUpload,
        memo = memo,
        thumbnailUrl = thumbnailUrl,
        hasMusic = hasMusic,
        contentAccess = contentAccess,
        richMetadata = richMetadata,
    )

internal fun TrackEntity.toDomain(): Track =
    Track(
        id = id.takeIf { it != 0L },
        seriesId = mangaId,
        syncId = syncId,
        remoteId = remoteId,
        libraryId = libraryId,
        title = title,
        lastChapterRead = lastChapterRead,
        totalChapters = totalChapters,
        status = status,
        score = score,
        trackingUrl = remoteUrl,
        startedReadingDate = startDate,
        finishedReadingDate = finishDate,
        private = private,
    )

internal fun Track.toEntity(): TrackEntity =
    TrackEntity(
        id = id ?: 0L,
        mangaId = seriesId,
        syncId = syncId,
        remoteId = remoteId,
        libraryId = libraryId,
        title = title,
        lastChapterRead = lastChapterRead,
        totalChapters = totalChapters,
        status = status,
        score = score,
        remoteUrl = trackingUrl,
        startDate = startedReadingDate,
        finishDate = finishedReadingDate,
        private = private,
    )

internal fun CategoryEntity.toDomain(): Category =
    Category(
        id = id,
        name = name,
        order = sort,
        flags = flags,
        seriesOrder = parseSeriesOrder(mangaOrder),
    )

internal fun Category.toEntity(): CategoryEntity =
    CategoryEntity(
        id = id,
        name = name,
        sort = order,
        flags = flags,
        mangaOrder = seriesOrder.joinToString(CATEGORY_ORDER_SEPARATOR),
    )

internal fun HistoryEntity.toDomain(): History =
    History(
        id = id,
        chapterId = chapterId,
        lastRead = lastRead,
        timeRead = timeRead,
    )

internal fun History.toEntity(): HistoryEntity =
    HistoryEntity(
        id = id,
        chapterId = chapterId,
        lastRead = lastRead,
        timeRead = timeRead,
    )

internal fun ReadingSessionEntity.toDomain(): ReadingSession =
    ReadingSession(
        id = id,
        seriesId = seriesId,
        chapterId = chapterId,
        startedAt = startedAt,
        endedAt = endedAt,
        durationMs = durationMs,
        pagesTurned = pagesTurned,
    )

internal fun ReadingSession.toEntity(): ReadingSessionEntity =
    ReadingSessionEntity(
        id = id,
        seriesId = seriesId,
        chapterId = chapterId,
        startedAt = startedAt,
        endedAt = endedAt,
        durationMs = durationMs,
        pagesTurned = pagesTurned,
    )

internal fun StubSourceEntity.toDomain(): StubSource =
    StubSource(
        id = id,
        lang = lang,
        name = name,
    )

internal fun StubSource.toEntity(): StubSourceEntity =
    StubSourceEntity(
        id = id,
        lang = lang,
        name = name,
    )

internal fun PageBookmarkEntity.toDomain(): PageBookmark =
    PageBookmark(
        id = id,
        seriesId = seriesId,
        chapterId = chapterId,
        pageIndex = pageIndex,
        scrollOffsetRatio = scrollOffsetRatio,
        cropX = cropX,
        cropY = cropY,
        cropW = cropW,
        cropH = cropH,
        tag = tag,
        noteMarkdown = noteMarkdown,
        color = color,
        createdAt = createdAt,
    )

internal fun PageBookmark.toEntity(): PageBookmarkEntity =
    PageBookmarkEntity(
        id = id,
        seriesId = seriesId,
        chapterId = chapterId,
        pageIndex = pageIndex,
        scrollOffsetRatio = scrollOffsetRatio,
        cropX = cropX,
        cropY = cropY,
        cropW = cropW,
        cropH = cropH,
        tag = tag,
        noteMarkdown = noteMarkdown,
        color = color,
        createdAt = createdAt,
    )

private fun parseGenres(raw: String?): List<String> =
    raw
        ?.split(",")
        ?.mapNotNull { tag -> tag.trim().takeUnless(String::isBlank) }
        .orEmpty()

private fun parseScanlators(raw: String?): List<String> =
    raw
        ?.takeIf(String::isNotBlank)
        ?.split(SCANLATOR_SEPARATOR)
        ?.filter(String::isNotBlank)
        .orEmpty()

private fun parseSeriesOrder(raw: String): List<Long> {
    if (raw.isBlank() || raw.first().isLetter()) {
        return emptyList()
    }
    return raw.split(CATEGORY_ORDER_SEPARATOR).mapNotNull(String::toLongOrNull)
}
