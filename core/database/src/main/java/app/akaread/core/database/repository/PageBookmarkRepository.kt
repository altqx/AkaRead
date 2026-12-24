package app.akaread.core.database.repository

import app.akaread.core.database.AkaReadDatabase
import app.akaread.core.model.PageBookmark
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class PageBookmarkRepository
    @Inject
    constructor(
        private val database: AkaReadDatabase,
    ) {
        private val dao = database.pageBookmarkDao()

        fun observeAll(): Flow<List<PageBookmark>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

        fun observeBySeriesId(seriesId: Long): Flow<List<PageBookmark>> =
            dao.observeBySeriesId(seriesId).map { list -> list.map { it.toDomain() } }

        fun observeByChapterId(chapterId: Long): Flow<List<PageBookmark>> =
            dao.observeByChapterId(chapterId).map { list -> list.map { it.toDomain() } }

        suspend fun getAll(): List<PageBookmark> = dao.getAll().map { it.toDomain() }

        suspend fun getById(id: Long): PageBookmark? = dao.getById(id)?.toDomain()

        suspend fun getBySeriesId(seriesId: Long): List<PageBookmark> = dao.getBySeriesId(seriesId).map { it.toDomain() }

        suspend fun getByChapterId(chapterId: Long): List<PageBookmark> = dao.getByChapterId(chapterId).map { it.toDomain() }

        suspend fun getByChapterAndPage(
            chapterId: Long,
            pageIndex: Int,
        ): List<PageBookmark> = dao.getByChapterAndPage(chapterId, pageIndex).map { it.toDomain() }

        suspend fun upsert(bookmark: PageBookmark): Long =
            if (bookmark.id > 0L) {
                dao.update(bookmark.toEntity())
                bookmark.id
            } else {
                dao.insert(bookmark.toEntity())
            }

        suspend fun insertAll(bookmarks: List<PageBookmark>): List<Long> = dao.insertAll(bookmarks.map { it.toEntity() })

        suspend fun deleteById(id: Long) = dao.deleteById(id)

        suspend fun deleteByChapterAndPage(
            chapterId: Long,
            pageIndex: Int,
        ) = dao.deleteByChapterAndPage(chapterId, pageIndex)

        suspend fun deleteByChapterId(chapterId: Long) = dao.deleteByChapterId(chapterId)

        suspend fun deleteBySeriesId(seriesId: Long) = dao.deleteBySeriesId(seriesId)

        suspend fun deleteAll() = dao.deleteAll()
    }
