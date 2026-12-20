package app.akaread.core.database.repository

import app.akaread.core.database.AkaReadDatabase
import app.akaread.core.model.Chapter
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ChapterRepository
    @Inject
    constructor(
        private val database: AkaReadDatabase,
    ) {
        private val dao = database.chapterDao()

        fun observeBySeriesId(seriesId: Long): Flow<List<Chapter>> =
            dao.observeByMangaId(seriesId).map { list -> list.map { it.toDomain() } }

        suspend fun getById(id: Long): Chapter? = dao.getById(id)?.toDomain()

        suspend fun getBySeriesId(seriesId: Long): List<Chapter> = dao.getByMangaId(seriesId).map { it.toDomain() }

        suspend fun getBySeriesIds(seriesIds: List<Long>): Map<Long, List<Chapter>> =
            if (seriesIds.isEmpty()) {
                emptyMap()
            } else {
                seriesIds
                    .chunked(SQLITE_BATCH_SIZE)
                    .flatMap { chunk -> dao.getByMangaIds(chunk).map { it.toDomain() } }
                    .groupBy { it.seriesId }
            }

        suspend fun getByUrlAndSeriesId(
            url: String,
            seriesId: Long,
        ): Chapter? = dao.getByUrlAndMangaId(url, seriesId)?.toDomain()

        suspend fun upsert(chapter: Chapter): Long = dao.upsert(chapter.toEntity())

        suspend fun upsertAll(chapters: List<Chapter>): List<Long> = dao.upsertAll(chapters.map { it.toEntity() })

        suspend fun updateReadProgress(
            id: Long,
            read: Boolean,
            lastPageRead: Int,
            pagesLeft: Int,
        ) = dao.updateReadProgress(id, read, lastPageRead, pagesLeft)

        suspend fun updateBookmark(
            id: Long,
            bookmark: Boolean,
        ) = dao.updateBookmark(id, bookmark)

        suspend fun deleteById(id: Long) = dao.deleteById(id)

        suspend fun deleteByIds(ids: List<Long>) {
            ids.chunked(SQLITE_BATCH_SIZE).forEach { chunk -> dao.deleteByIds(chunk) }
        }

        suspend fun deleteBySeriesId(seriesId: Long) = dao.deleteByMangaId(seriesId)
    }
