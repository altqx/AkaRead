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

        suspend fun deleteById(id: Long) = dao.deleteById(id)

        suspend fun deleteByChapterAndPage(
            chapterId: Long,
            pageIndex: Int,
        ) = dao.deleteByChapterAndPage(chapterId, pageIndex)
    }
